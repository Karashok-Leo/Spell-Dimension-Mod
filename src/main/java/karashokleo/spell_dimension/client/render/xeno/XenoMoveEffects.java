package karashokleo.spell_dimension.client.render.xeno;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.*;

public final class XenoMoveEffects
{
    private static final int TRAIL_SAMPLES = 8;
    private static final double MAX_POSE_HISTORY_AGE = 24;
    private static final Map<XenoEntity, History> HISTORIES = new IdentityHashMap<>();

    public record PoseSample(double age, XenoMotion.Pose pose, XenoDigits.ContactData[] contacts)
    {
    }

    private record TrailSample(double age, double x, double z)
    {
    }

    private static final class History
    {
        private long castSeq = -1;
        private long lastSampleTick = Long.MIN_VALUE;
        private final ArrayDeque<PoseSample> poses = new ArrayDeque<>();
        @SuppressWarnings("unchecked")
        private final List<TrailSample>[] trails = new List[XenoDigits.COUNT];

        private History()
        {
            for (int i = 0; i < XenoDigits.COUNT; i++)
            {
                trails[i] = new ArrayList<>();
            }
        }

        private void reset(long seq)
        {
            castSeq = seq;
            lastSampleTick = Long.MIN_VALUE;
            poses.clear();
            for (int i = 0; i < XenoDigits.COUNT; i++)
            {
                trails[i].clear();
            }
        }
    }

    public static void register()
    {
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> HISTORIES.remove(entity));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> HISTORIES.clear());
        ClientTickEvents.END_WORLD_TICK.register(world ->
        {
            long now = world.getTime();
            for (var entry : HISTORIES.entrySet())
            {
                XenoEntity boss = entry.getKey();
                XenoSnapshot state = boss.snapshot();
                if (state == null || boss.getWorld() != world)
                {
                    continue;
                }
                XenoRenderFrame frame = boss.renderFrame(now, 1f);
                if (frame != null)
                {
                    record(boss, frame, state.site().origin(), world);
                }
            }
        });
    }

    public static void record(XenoEntity boss, XenoRenderFrame frame, Vec3d origin, World world)
    {
        History history = HISTORIES.computeIfAbsent(boss, k -> new History());
        if (history.castSeq != frame.castSeq())
        {
            history.reset(frame.castSeq());
        }
        if (frame.sampleTick() <= history.lastSampleTick)
        {
            return;
        }
        history.lastSampleTick = frame.sampleTick();
        XenoMotion.Pose pose = frame.pose();
        XenoDigits.ContactData[] contacts = frame.contacts();
        if (pose != null && contacts != null)
        {
            history.poses.addLast(new PoseSample(frame.age(), pose, contacts));
            while (!history.poses.isEmpty() && frame.age() - history.poses.peekFirst().age() > MAX_POSE_HISTORY_AGE)
            {
                history.poses.removeFirst();
            }
            int mask = frame.visual().trailMask;
            if (mask != 0)
            {
                for (int i = 0; i < XenoDigits.COUNT; i++)
                {
                    if ((mask & (1 << i)) != 0)
                    {
                        Vec3d pad = XenoDigits.digit(i).plant(world, contacts[i], pose, i).pad();
                        history.trails[i].add(new TrailSample(frame.age(), pad.x - origin.x, pad.z - origin.z));
                    }
                }
            }
        }
    }

    @Nullable
    public static PoseSample samplePose(XenoEntity boss, double targetAge)
    {
        History history = HISTORIES.get(boss);
        if (history == null || history.poses.isEmpty())
        {
            return null;
        }
        PoseSample prev = null;
        for (PoseSample sample : history.poses)
        {
            if (sample.age() >= targetAge)
            {
                if (prev == null)
                {
                    return null;
                }
                double span = sample.age() - prev.age();
                double t = span > 1.e-6 ? MathHelper.clamp((targetAge - prev.age()) / span, 0, 1) : 1;
                return new PoseSample(
                    targetAge,
                    XenoRenderFrame.lerpPose(prev.pose(), sample.pose(), t),
                    XenoRenderFrame.lerpContacts(prev.contacts(), sample.contacts(), t)
                );
            }
            prev = sample;
        }
        return prev;
    }

    protected static void bind(ShaderProgram xeno, World world, XenoEntity boss, XenoMotion motion, Vec3d origin, double age, float seconds, float opening, XenoVisual visual, Vec3d aim, @Nullable XenoMotion.Pose pose, XenoDigits.ContactData @Nullable [] contacts)
    {
        xeno.getUniformOrDefault("Aim").set(aim.subtract(origin).toVector3f());
        xeno.getUniformOrDefault("Crush").set(visual.crush);
        xeno.getUniformOrDefault("Source").set(visual.source.subtract(origin).toVector3f());
        xeno.getUniformOrDefault("Cast").set(visual.drawn, visual.palm.lengthSquared() > 0 ? 1f : 0f, (float) (age - motion.timeline().begin()), visual.launchAge);
        xeno.getUniformOrDefault("CutA").set(visual.cutA.subtract(origin).toVector3f());
        xeno.getUniformOrDefault("Palm").set(visual.palm.toVector3f());
        xeno.getUniformOrDefault("CutC").set(visual.cutC.subtract(origin).toVector3f());
        xeno.getUniformOrDefault("Spell").set(visual.lid, visual.flight, visual.waveTicks > 0 ? 1f : 0f, (float) visual.waveTicks);
        xeno.getUniformOrDefault("Phase").set(seconds, opening, visual.heat, visual.beam);
        xeno.getUniformOrDefault("Strike").set(visual.strikeAge, visual.warning, visual.radius);
        float furrows = visual.furrows;
        xeno.getUniformOrDefault("TrailSamples").set(furrows > 0 ? TRAIL_SAMPLES : 0);
        if (furrows > 0)
        {
            History history = HISTORIES.get(boss);
            for (int i = 0; i < XenoDigits.COUNT; i++)
            {
                Matrix4f trail = new Matrix4f().zero();
                List<TrailSample> curve = buildTrailCurve(history, world, origin, age, visual.trailMask, pose, contacts, i);
                if (!curve.isEmpty())
                {
                    double first = curve.get(0).age();
                    double last = curve.get(curve.size() - 1).age();
                    for (int k = 0; k < TRAIL_SAMPLES; k++)
                    {
                        double t = MathHelper.lerp(k / (TRAIL_SAMPLES - 1.), first, last);
                        TrailSample pt = sampleTrail(curve, t);
                        trail.set(k / 2, k % 2 * 2, (float) pt.x());
                        trail.set(k / 2, k % 2 * 2 + 1, (float) pt.z());
                    }
                }
                xeno.getUniformOrDefault("Trail" + i).set(trail);
            }
        }
        Vec3d control = motion.b().subtract(origin);
        xeno.getUniformOrDefault("DragA").set(motion.a().subtract(origin).toVector3f());
        xeno.getUniformOrDefault("DragB").set((float) control.x, (float) control.y, (float) control.z, furrows);
        xeno.getUniformOrDefault("DragC").set(motion.c().subtract(origin).toVector3f());
    }

    private static List<TrailSample> buildTrailCurve(@Nullable History history, World world, Vec3d origin, double age, int trailMask, @Nullable XenoMotion.Pose pose, XenoDigits.ContactData @Nullable [] contacts, int digit)
    {
        List<TrailSample> recorded = history != null ? history.trails[digit] : List.of();
        boolean live = (trailMask & (1 << digit)) != 0 && pose != null && contacts != null;
        if (recorded.isEmpty() && !live)
        {
            return List.of();
        }
        List<TrailSample> curve = new ArrayList<>(recorded.size() + 1);
        for (TrailSample s : recorded)
        {
            if (s.age() <= age)
            {
                curve.add(s);
            }
        }
        if (live)
        {
            Vec3d pad = XenoDigits.digit(digit).plant(world, contacts[digit], pose, digit).pad();
            if (curve.isEmpty() || age > curve.get(curve.size() - 1).age())
            {
                curve.add(new TrailSample(age, pad.x - origin.x, pad.z - origin.z));
            }
        }
        return curve;
    }

    private static TrailSample sampleTrail(List<TrailSample> curve, double age)
    {
        if (curve.size() == 1 || age <= curve.get(0).age())
        {
            return curve.get(0);
        }
        int lastIdx = curve.size() - 1;
        if (age >= curve.get(lastIdx).age())
        {
            return curve.get(lastIdx);
        }
        for (int i = 1; i <= lastIdx; i++)
        {
            TrailSample b = curve.get(i);
            if (b.age() >= age)
            {
                TrailSample a = curve.get(i - 1);
                double span = b.age() - a.age();
                double t = span > 1.e-6 ? (age - a.age()) / span : 1;
                return new TrailSample(age, MathHelper.lerp(t, a.x(), b.x()), MathHelper.lerp(t, a.z(), b.z()));
            }
        }
        return curve.get(lastIdx);
    }
}
