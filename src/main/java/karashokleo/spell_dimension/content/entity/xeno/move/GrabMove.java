package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.*;

public final class GrabMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(4.5f, 100, XenoMoves.HAND_WEIGHT, true, true, 8, null, 0);
    private static final double LIFT = .36;
    private static final double TURNED = .66;
    private static final int SQUEEZE = 12;

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoTimeline timeline(int ticks)
    {
        XenoTimeline t = XenoTimeline.standard(ticks);
        int end = Math.round(ticks * .85f);
        return new XenoTimeline(t.begin(), end, t.impact(), Math.round(ticks * .275f), end);
    }

    private static double closure(XenoMotion m, double age)
    {
        return ease((age - m.timeline().firstActive()) / (m.ticks() * .105));
    }

    private static boolean crushTick(XenoMotion m, int age)
    {
        return age > m.ticks() * TURNED && age <= m.timeline().end() && (m.timeline().end() - age) % SQUEEZE == 0;
    }

    private static int releaseAt(XenoMotion m)
    {
        return m.timeline().end() + Math.max(1, Math.round(m.ticks() * .055f));
    }

    // A tightening envelope under the individual compressions. The last pulse
    // coincides with the finishing damage, before the pads peel away.
    private static double pressure(XenoMotion m, double age)
    {
        double dt = m.timeline().end() - age;
        double pulse = .5 + .5 * Math.cos(dt * 2 * Math.PI / SQUEEZE);
        double build = ease(1 - dt / (m.timeline().end() - m.ticks() * TURNED));
        double release = ease(1 + dt / (releaseAt(m) - m.timeline().end()));
        return build * release * (.87 + .13 * pulse * pulse);
    }

    @Override
    public int tail(XenoMotion m)
    {
        return Math.min(12, m.ticks() - releaseAt(m));
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
        XenoMotion m = frame.motion();
        double age = frame.age();
        int ticks = m.ticks();
        double u = age / ticks;
        Vec3d rest = frame.rest();
        double dive = ease(Math.pow(Math.max(0, age / m.timeline().firstActive()), 1.42));
        double close = closure(m, age);
        double lift = ease((u - LIFT) / (TURNED - LIFT));
        double release = ease((age - m.timeline().end()) / (ticks * .091));
        double recovery = ease((ticks - age) / (ticks - releaseAt(m)));
        g.weight = ease(age / (m.timeline().firstActive() * .85)) * ease((ticks - age) / (ticks - m.timeline().end()));
        g.cup = close * (1 - release);
        g.pressure = pressure(m, age);
        double turn = ease((u - .406) / (TURNED - .406));
        double shake = .09 * g.pressure;
        Vec3d center = m.a().add(2.3 * lift + shake * Math.sin(age * 1.51), 1.5 + 2.76 * close + 17.5 * lift - 2.8 * release + shake * Math.sin(age * 1.89), -3.5 * lift + 2.1 * release + shake * Math.cos(age * 1.24));
        g.anchor = rest.lerp(center, dive * recovery);
        g.local = GRIP.multiply(dive * recovery);
        g.wrist = arm -> arm.face(DOWN, 0).lerp(new XenoArm.Angles(1.41, -.12, .20), turn);
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.hand(frame);
        output.ghosts = List.of();
        if (frame.casting() && frame.held())
        {
            output.source = frame.pose().palmGripAnchor();
            output.crush = (float) frame.pose().pressure();
        }
    }

    @Override
    public Execution createExecution()
    {
        return new Cast();
    }

    private static final class Cast implements Execution
    {
        private final Map<Integer, Vec3d> held = new HashMap<>();

        @Override
        public Step tick(MoveContext context, int time)
        {
            XenoMotion m = context.snapshot().motion();
            int catchAt = m.timeline().firstActive();
            if (time < catchAt || time > releaseAt(m))
            {
                return Step.CONTINUE;
            }
            XenoMotion.Pose pose = context.pose(time);
            Vec3d center = pose.palmGripAnchor();
            if (time == catchAt)
            {
                for (LivingEntity e : context.nearby(m.a(), m.radius() * HAND_SCALE, 5 * HAND_SCALE))
                {
                    if (!context.visible(center, e))
                    {
                        continue;
                    }
                    held.put(e.getId(), e.getPos().add(0, e.getHeight() * .5, 0).subtract(center));
                    context.markConnected(e);
                }
            }
            if (time == catchAt && held.isEmpty())
            {
                return Step.WITHDRAW;
            }
            int previous = held.size();
            boolean releasing = time == releaseAt(m);
            Vec3d velocity = releasing ? center.subtract(context.pose(time - 1).palmGripAnchor()).multiply(.34) : Vec3d.ZERO;
            double closure = closure(m, time);
            double release = XenoMotion.ease((time - m.timeline().end()) / (double) (releaseAt(m) - m.timeline().end()));
            boolean finish = time == m.timeline().end();
            boolean squeeze = crushTick(m, time);
            if (squeeze && !held.isEmpty())
            {
                context.sound(SoundEvents.BLOCK_RESPAWN_ANCHOR_DEPLETE.value(), 6, finish ? .54f : .8f);
            }
            held.entrySet().removeIf(
                entry ->
                {
                    int id = entry.getKey();
                    LivingEntity e = context.held(id);
                    if (e == null)
                    {
                        return true;
                    }
                    Vec3d offset = entry.getValue();
                    double size = Math.max(1, offset.length());
                    Vec3d pocket = pose.across().multiply(offset.x / size * (.73 - .41 * pose.pressure())).add(pose.down().multiply(.91 + offset.z / size * .54)).add(pose.palm().multiply(-.22 + 1.02 * release));
                    Vec3d pos = center.add(offset.lerp(pocket, closure)).add(0, -e.getHeight() * .5, 0);
                    context.moveHeld(e, pos, velocity);
                    if (squeeze)
                    {
                        context.strike(e, finish ? 32 : 5);
                    }
                    return releasing || !e.isAlive();
                }
            );
            if (time == catchAt || previous != held.size())
            {
                context.syncHeld(held.keySet().stream().mapToInt(Integer::intValue).toArray());
            }
            return Step.CONTINUE;
        }

        @Override
        public void stop(MoveContext context, StopReason reason)
        {
            held.clear();
        }
    }
}
