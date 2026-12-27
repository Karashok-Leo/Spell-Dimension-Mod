package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.function.Function;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.*;

public final class XenoHandRig
{
    private static final Vec3d HANG = new Vec3d(.19, -1, .28).normalize();

    public record Frame(XenoMotion motion, Vec3d opening, double age, double travel, double tuck, Vec3d rest, double active, double finish, double progress)
    {
        public Drop drop()
        {
            Vec3d a = motion.a();
            int ticks = motion.ticks();
            int impact = motion.timeline().impact();
            double wind = ease(age / ticks / .39);
            double drop = Math.pow(MathHelper.clamp((age - ticks * .39) / (impact - ticks * .39), 0, 1), 2.3);
            double after = age - impact;
            double recover = ease(after / (ticks - impact));
            double press = ease(after / 1.7) * (1 - ease((after - 1.7) / 3.2));
            double bounce = ease((after - 2) / 3.1) * (1 - ease((after - 5) / 5.6));
            Vec3d ready = new Vec3d(MathHelper.lerp(.5, opening.x + 3, a.x), Math.max(opening.y - 15, a.y + XenoPlacement.DROP), MathHelper.lerp(.54, opening.z - 4, a.z));
            Vec3d anchor = rest.lerp(ready, wind).lerp(a, drop).lerp(rest, recover);
            return new Drop(anchor, wind, drop, after, recover, press, bounce);
        }
    }

    public record Drop(Vec3d anchor, double wind, double fall, double after, double recover, double press, double bounce)
    {
        public double contact()
        {
            return fall * (1 - recover);
        }
    }

    public static final class Gesture
    {
        public Vec3d anchor;
        public Vec3d local = Vec3d.ZERO;
        public Vec3d drive = DOWN;
        public double lead;
        public double clearance;
        public Function<XenoArm.Frame, XenoArm.Angles> wrist;
        public double weight;
        public double fist;
        public double sweep;
        public double flat;
        public double claw;
        public double point;
        public double cup;
        public double pressure;

        private Gesture(Frame frame)
        {
            anchor = frame.rest();
            weight = frame.active();
        }
    }

    protected static Pose solve(XenoMove.Hand move, XenoMotion m, Vec3d opening, double age)
    {
        int ticks = m.ticks();
        int entry = m.entry();
        double retreat = age - (m.closing() - m.start());
        int tail = move.tail(m);
        age = Math.min(age, m.closing() - m.start());
        double out = MathHelper.clamp((age - ticks + tail) / (entry + tail), 0, 1);
        out += (1 - out) * MathHelper.clamp(retreat / m.exit(), 0, 1);
        // Freeze the incoming clock on interruption. Fingers relax first,
        // followed by the wrist and then the folding elbow on the return arc.
        double in = MathHelper.clamp(1 + age / entry, 0, 1);
        double travel = ease(in) * (1 - ease(out));
        double tuck = 1 - ease((in - .29) / .62) * (1 - ease(out / .32));
        double clock = m.seconds(age);
        double bob = Math.sin(clock * 1.45);
        Vec3d rest = opening.add(1 + 1.65 * Math.cos(clock * .85), -19.2 + 1.12 * bob, -3 + 1.6 * bob);
        double finish = ease((age - m.timeline().end()) / (ticks - m.timeline().end()));
        double active = ease(age / m.timeline().begin());
        Frame frame = new Frame(m, opening, age, travel, tuck, rest, active, finish, move.progress(m, age));
        Gesture g = new Gesture(frame);
        move.gesture(frame, g);
        double articulate = 1 - ease(out / .49);
        Vec3d anchor = rest.lerp(g.anchor, articulate);
        Vec3d local = g.local.multiply(articulate);
        // Solve the wrist offset iteratively because its orientation depends on the elbow.
        Vec3d wrist = anchor;
        for (int i = 0; ; i++)
        {
            XenoArm arm = XenoArm.solve(opening, wrist, travel, g.drive, g.lead * articulate, g.clearance);
            XenoArm.Angles angles = new XenoArm.Angles(.22, 0, 0).lerp(arm.forearm().point(HANG, .22), .64);
            if (g.wrist != null)
            {
                angles = angles.lerp(g.wrist.apply(arm.forearm()), g.weight * articulate);
            }
            if (travel < 1)
            {
                angles = arm.forearm().point(SKY_RAY.negate(), .10).lerp(angles, ease((travel - .21) / .79));
            }
            XenoArm.Frame hand = arm.forearm().rotate(angles);
            Vec3d next = anchor.subtract(hand.offset(local));
            if (i == 10 || wrist.squaredDistanceTo(next) < 1.e-8)
            {
                return new Pose(arm, hand, angles, g.fist * articulate, g.sweep * articulate, g.flat * articulate, g.claw * articulate, g.point * articulate, g.cup * articulate, g.pressure * articulate, travel, tuck);
            }
            wrist = next;
        }
    }
}
