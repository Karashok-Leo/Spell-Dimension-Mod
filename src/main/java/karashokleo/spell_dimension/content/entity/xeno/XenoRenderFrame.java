package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

public record XenoRenderFrame(long sampleTick, long castSeq, double age, @Nullable Vec3d gaze, XenoVisual visual, @Nullable XenoMotion.Pose pose, XenoDigits.ContactData @Nullable [] contacts)
{
    private static final int SCHEMA = 1;
    private static final String DATA_KEY = "d";

    public NbtCompound pack(Vec3d origin)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(384);
        try (DataOutputStream out = new DataOutputStream(bytes))
        {
            out.writeInt(SCHEMA);
            out.writeLong(sampleTick);
            out.writeLong(castSeq);
            out.writeDouble(age);
            out.writeBoolean(gaze != null);
            if (gaze != null)
            {
                writeRelative(out, gaze, origin);
            }
            out.writeFloat(visual.lid);
            out.writeFloat(visual.flight);
            out.writeFloat(visual.crush);
            out.writeFloat(visual.strikeAge);
            out.writeFloat(visual.warning);
            out.writeFloat(visual.heat);
            out.writeFloat(visual.beam);
            out.writeFloat(visual.radius);
            out.writeFloat(visual.drawn);
            out.writeFloat(visual.launchAge);
            out.writeFloat(visual.furrows);
            out.writeInt(visual.waveTicks);
            out.writeBoolean(visual.floor);
            out.writeByte(visual.trailMask);
            writeRelative(out, visual.source, origin);
            writeRelative(out, visual.aim, origin);
            writeVec(out, visual.palm);
            writeRelative(out, visual.cutA, origin);
            writeRelative(out, visual.cutC, origin);
            out.writeByte(visual.ghosts.size());
            for (XenoVisual.Ghost ghost : visual.ghosts)
            {
                out.writeFloat((float) ghost.lag());
                out.writeFloat((float) ghost.density());
            }
            out.writeBoolean(pose != null);
            if (pose != null)
            {
                writeRelative(out, pose.arm().shoulder(), origin);
                writeRelative(out, pose.arm().elbow(), origin);
                writeRelative(out, pose.arm().wrist(), origin);
                writeVec(out, pose.arm().forearm().thumb());
                writeVec(out, pose.arm().forearm().fingers());
                writeVec(out, pose.arm().forearm().palm());
                writeVec(out, pose.frame().thumb());
                writeVec(out, pose.frame().fingers());
                writeVec(out, pose.frame().palm());
                out.writeFloat((float) pose.angles().roll());
                out.writeFloat((float) pose.angles().flexion());
                out.writeFloat((float) pose.angles().deviation());
                out.writeFloat((float) pose.fist());
                out.writeFloat((float) pose.sweep());
                out.writeFloat((float) pose.flat());
                out.writeFloat((float) pose.claw());
                out.writeFloat((float) pose.point());
                out.writeFloat((float) pose.cup());
                out.writeFloat((float) pose.pressure());
                out.writeFloat((float) pose.travel());
                out.writeFloat((float) pose.tuck());
                for (int i = 0; i < XenoDigits.COUNT; i++)
                {
                    XenoDigits.ContactData c = contacts != null ? contacts[i] : XenoDigits.ContactData.NONE;
                    out.writeFloat((float) (c.level() - origin.y));
                    out.writeFloat((float) c.lift());
                    out.writeFloat((float) c.fan());
                    out.writeFloat((float) c.curl());
                    out.writeFloat((float) c.weight());
                    out.writeFloat((float) c.bend());
                }
            }
        } catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
        NbtCompound nbt = new NbtCompound();
        nbt.putByteArray(DATA_KEY, bytes.toByteArray());
        return nbt;
    }

    @Nullable
    public static XenoRenderFrame unpack(NbtCompound nbt, Vec3d origin)
    {
        if (nbt.isEmpty() || !nbt.contains(DATA_KEY, NbtElement.BYTE_ARRAY_TYPE))
        {
            return null;
        }
        byte[] raw = nbt.getByteArray(DATA_KEY);
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw)))
        {
            if (in.readInt() != SCHEMA)
            {
                throw new IllegalArgumentException("Unknown xeno render frame schema");
            }
            long sampleTick = in.readLong();
            long castSeq = in.readLong();
            double age = in.readDouble();
            Vec3d gaze = in.readBoolean() ? readRelative(in, origin) : null;
            XenoVisual visual = new XenoVisual();
            visual.lid = in.readFloat();
            visual.flight = in.readFloat();
            visual.crush = in.readFloat();
            visual.strikeAge = in.readFloat();
            visual.warning = in.readFloat();
            visual.heat = in.readFloat();
            visual.beam = in.readFloat();
            visual.radius = in.readFloat();
            visual.drawn = in.readFloat();
            visual.launchAge = in.readFloat();
            visual.furrows = in.readFloat();
            visual.waveTicks = in.readInt();
            visual.floor = in.readBoolean();
            visual.trailMask = in.readUnsignedByte();
            visual.source = readRelative(in, origin);
            visual.aim = readRelative(in, origin);
            visual.palm = readVec(in);
            visual.cutA = readRelative(in, origin);
            visual.cutC = readRelative(in, origin);
            int ghostCount = in.readUnsignedByte();
            List<XenoVisual.Ghost> ghosts = new ArrayList<>(ghostCount);
            for (int i = 0; i < ghostCount; i++)
            {
                ghosts.add(new XenoVisual.Ghost(in.readFloat(), in.readFloat()));
            }
            visual.ghosts = List.copyOf(ghosts);
            XenoMotion.Pose pose = null;
            XenoDigits.ContactData[] contacts = null;
            if (in.readBoolean())
            {
                Vec3d shoulder = readRelative(in, origin);
                Vec3d elbow = readRelative(in, origin);
                Vec3d wrist = readRelative(in, origin);
                XenoArm.Frame forearm = orthoFrame(readVec(in), readVec(in));
                XenoArm.Frame handFrame = orthoFrame(readVec(in), readVec(in));
                XenoArm.Angles angles = new XenoArm.Angles(in.readFloat(), in.readFloat(), in.readFloat());
                XenoArm arm = new XenoArm(shoulder, elbow, wrist, forearm);
                pose = new XenoMotion.Pose(
                    arm,
                    handFrame,
                    angles,
                    in.readFloat(),
                    in.readFloat(),
                    in.readFloat(),
                    in.readFloat(),
                    in.readFloat(),
                    in.readFloat(),
                    in.readFloat(),
                    in.readFloat(),
                    in.readFloat()
                );
                contacts = new XenoDigits.ContactData[XenoDigits.COUNT];
                for (int i = 0; i < XenoDigits.COUNT; i++)
                {
                    contacts[i] = new XenoDigits.ContactData(
                        in.readFloat() + origin.y,
                        in.readFloat(),
                        in.readFloat(),
                        in.readFloat(),
                        in.readFloat(),
                        in.readFloat()
                    );
                }
            }
            return new XenoRenderFrame(sampleTick, castSeq, age, gaze, visual, pose, contacts);
        } catch (IOException e)
        {
            throw new IllegalArgumentException("Malformed xeno render frame", e);
        }
    }

    public static XenoRenderFrame lerp(XenoRenderFrame a, XenoRenderFrame b, double t)
    {
        if (t <= 0 || a == b || a.castSeq != b.castSeq)
        {
            return t <= 0 ? a : b;
        }
        if (t >= 1)
        {
            return b;
        }
        float f = (float) t;
        Vec3d gaze = a.gaze != null && b.gaze != null ? a.gaze.lerp(b.gaze, t) : b.gaze;
        XenoVisual va = a.visual;
        XenoVisual vb = b.visual;
        XenoVisual visual = new XenoVisual();
        visual.lid = MathHelper.lerp(f, va.lid, vb.lid);
        visual.flight = va.flight >= 0 && vb.flight >= 0 ? MathHelper.lerp(f, va.flight, vb.flight) : vb.flight;
        visual.crush = va.crush >= 0 && vb.crush >= 0 ? MathHelper.lerp(f, va.crush, vb.crush) : vb.crush;
        visual.strikeAge = va.strikeAge > -5000 && vb.strikeAge > -5000 ? MathHelper.lerp(f, va.strikeAge, vb.strikeAge) : vb.strikeAge;
        visual.warning = MathHelper.lerp(f, va.warning, vb.warning);
        visual.heat = MathHelper.lerp(f, va.heat, vb.heat);
        visual.beam = MathHelper.lerp(f, va.beam, vb.beam);
        visual.radius = MathHelper.lerp(f, va.radius, vb.radius);
        visual.drawn = MathHelper.lerp(f, va.drawn, vb.drawn);
        visual.launchAge = MathHelper.lerp(f, va.launchAge, vb.launchAge);
        visual.furrows = MathHelper.lerp(f, va.furrows, vb.furrows);
        visual.waveTicks = vb.waveTicks;
        visual.floor = vb.floor;
        visual.trailMask = vb.trailMask;
        visual.source = va.source.lerp(vb.source, t);
        visual.aim = va.aim.lerp(vb.aim, t);
        visual.palm = va.palm.lerp(vb.palm, t);
        visual.cutA = va.cutA.lerp(vb.cutA, t);
        visual.cutC = va.cutC.lerp(vb.cutC, t);
        visual.ghosts = vb.ghosts;
        XenoMotion.Pose pose = null;
        XenoDigits.ContactData[] contacts = null;
        if (a.pose != null && b.pose != null && a.contacts != null && b.contacts != null)
        {
            pose = lerpPose(a.pose, b.pose, t);
            contacts = lerpContacts(a.contacts, b.contacts, t);
        } else if (b.pose != null)
        {
            pose = b.pose;
            contacts = b.contacts;
        }
        return new XenoRenderFrame(b.sampleTick, b.castSeq, MathHelper.lerp(t, a.age, b.age), gaze, visual, pose, contacts);
    }

    public static XenoMotion.Pose lerpPose(XenoMotion.Pose a, XenoMotion.Pose b, double t)
    {
        XenoArm arm = new XenoArm(
            a.arm().shoulder().lerp(b.arm().shoulder(), t),
            a.arm().elbow().lerp(b.arm().elbow(), t),
            a.arm().wrist().lerp(b.arm().wrist(), t),
            orthoFrame(a.arm().forearm().thumb().lerp(b.arm().forearm().thumb(), t), a.arm().forearm().fingers().lerp(b.arm().forearm().fingers(), t))
        );
        XenoArm.Frame frame = orthoFrame(a.frame().thumb().lerp(b.frame().thumb(), t), a.frame().fingers().lerp(b.frame().fingers(), t));
        return new XenoMotion.Pose(
            arm,
            frame,
            a.angles().lerp(b.angles(), t),
            MathHelper.lerp(t, a.fist(), b.fist()),
            MathHelper.lerp(t, a.sweep(), b.sweep()),
            MathHelper.lerp(t, a.flat(), b.flat()),
            MathHelper.lerp(t, a.claw(), b.claw()),
            MathHelper.lerp(t, a.point(), b.point()),
            MathHelper.lerp(t, a.cup(), b.cup()),
            MathHelper.lerp(t, a.pressure(), b.pressure()),
            MathHelper.lerp(t, a.travel(), b.travel()),
            MathHelper.lerp(t, a.tuck(), b.tuck())
        );
    }

    public static XenoDigits.ContactData[] lerpContacts(XenoDigits.ContactData[] a, XenoDigits.ContactData[] b, double t)
    {
        XenoDigits.ContactData[] out = new XenoDigits.ContactData[XenoDigits.COUNT];
        for (int i = 0; i < XenoDigits.COUNT; i++)
        {
            XenoDigits.ContactData ca = a[i];
            XenoDigits.ContactData cb = b[i];
            out[i] = new XenoDigits.ContactData(
                MathHelper.lerp(t, ca.level(), cb.level()),
                MathHelper.lerp(t, ca.lift(), cb.lift()),
                MathHelper.lerp(t, ca.fan(), cb.fan()),
                MathHelper.lerp(t, ca.curl(), cb.curl()),
                MathHelper.lerp(t, ca.weight(), cb.weight()),
                MathHelper.lerp(t, ca.bend(), cb.bend())
            );
        }
        return out;
    }

    private static XenoArm.Frame orthoFrame(Vec3d thumb, Vec3d fingers)
    {
        Vec3d f = fingers.lengthSquared() < 1.e-8 ? new Vec3d(0, -1, 0) : fingers.normalize();
        Vec3d t = thumb.subtract(f.multiply(thumb.dotProduct(f)));
        if (t.lengthSquared() < 1.e-8)
        {
            t = Math.abs(f.y) < .9 ? new Vec3d(0, 1, 0).crossProduct(f) : new Vec3d(1, 0, 0).crossProduct(f);
        }
        t = t.normalize();
        Vec3d p = t.crossProduct(f).normalize();
        return new XenoArm.Frame(t, f, p);
    }

    private static void writeRelative(DataOutputStream out, Vec3d v, Vec3d origin) throws IOException
    {
        out.writeFloat((float) (v.x - origin.x));
        out.writeFloat((float) (v.y - origin.y));
        out.writeFloat((float) (v.z - origin.z));
    }

    private static Vec3d readRelative(DataInputStream in, Vec3d origin) throws IOException
    {
        return new Vec3d(in.readFloat() + origin.x, in.readFloat() + origin.y, in.readFloat() + origin.z);
    }

    private static void writeVec(DataOutputStream out, Vec3d v) throws IOException
    {
        out.writeFloat((float) v.x);
        out.writeFloat((float) v.y);
        out.writeFloat((float) v.z);
    }

    private static Vec3d readVec(DataInputStream in) throws IOException
    {
        return new Vec3d(in.readFloat(), in.readFloat(), in.readFloat());
    }
}
