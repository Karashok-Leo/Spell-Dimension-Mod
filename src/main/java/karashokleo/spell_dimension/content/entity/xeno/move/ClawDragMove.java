package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.*;

public final class ClawDragMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(2.1f, XenoMoves.HAND_TICKS, XenoMoves.HAND_WEIGHT, true, true, 11, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoTimeline timeline(int ticks)
    {
        return XenoTimeline.standard(ticks).trace();
    }

    @Override
    public XenoOrder.Path path(Input input)
    {
        if (input.kind() != Kind.LOCKED)
        {
            return Hand.super.path(input);
        }
        Vec3d p = input.point();
        return XenoOrder.Path.line(p, new Vec3d(10, 0, 0));
    }

    @Override
    public double progress(double linear)
    {
        return ease(linear);
    }

    @Override
    public Vec3d aim(XenoMotion m, Vec3d focus, double age)
    {
        return m.path(progress(m, age));
    }

    private static double hookAt(XenoMotion m, int digit)
    {
        return m.timeline().begin() + switch (digit)
        {
            case 0 -> 3.1;
            case 1 -> .65;
            case 2 -> 0;
            case 3 -> 1.5;
            default -> 2.4;
        } * Math.min(1., m.ticks() / 60.);
    }

    private static double peelAt(XenoMotion m, int digit)
    {
        return m.timeline().end() - Math.abs(2 - digit) * Math.min(1.64, m.ticks() * .03);
    }

    @Override
    public int tail(XenoMotion m)
    {
        return Math.min(18, m.ticks() - m.timeline().end());
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
        XenoMotion m = frame.motion();
        double t = frame.progress();
        double finish = frame.finish();
        double active = frame.active();
        Vec3d rest = frame.rest();
        g.weight = g.claw = active * (1 - finish);
        Vec3d direction = m.lean(t);
        // Keep the right thumb on the same side on a reversal.
        g.lead = g.claw;
        Vec3d axis = new Vec3d(.82, 0, .57);
        g.drive = axis.add(direction.multiply(1.8 * axis.dotProduct(direction))).normalize().add(0, -.49, 0).normalize();
        g.anchor = rest.lerp(m.path(t), g.claw);
        g.local = new Vec3d(-.74, 12.45, 5.79).multiply(g.claw);
        g.wrist = arm -> arm.face(DOWN, .14 * arm.thumb().dotProduct(direction));
    }

    @Override
    public XenoDigits.Contact contact(XenoMotion m, double age, int i)
    {
        double progress = progress(m, age);
        double lift = 1 - ease(1 + (age - hookAt(m, i)) / 4) + ease((age - peelAt(m, i)) / 4);
        double fan = .87 + .38 * Math.sin(progress * 4.1 + i * .71);
        double curl = .43 + .12 * Math.sin(progress * 5.1 - i);
        return new XenoDigits.Contact(m.path(progress).y, lift * 1.86, fan, curl, XenoMotion.Pose::claw, 0);
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.hand(frame);
        XenoMotion m = frame.state().motion();
        double age = frame.age();
        if (frame.casting() && age >= m.timeline().begin())
        {
            output.furrows = (float) ease((m.ticks() - age) / (m.ticks() - m.timeline().end()));
            int mask = 0;
            for (int i = 0; i < XenoDigits.COUNT; i++)
            {
                if (age >= hookAt(m, i) && age <= peelAt(m, i))
                {
                    mask |= 1 << i;
                }
            }
            output.trailMask = mask;
        }
    }

    @Override
    public Execution createExecution()
    {
        return new Cast();
    }

    private static final class Cast implements Execution
    {
        private final XenoTrace trace = new XenoTrace();

        @Override
        public Step tick(MoveContext context, int time)
        {
            XenoMotion m = context.snapshot().motion();
            if (m.timeline().active(time))
            {
                trace.trace(
                    context,
                    time,
                    .65,
                    XenoTrace.INTERVAL,
                    1.1f,
                    (age, point) ->
                    {
                        XenoMotion.Pose hand = context.pose(age);
                        Vec3d center = null;
                        Vec3d push = m.tangent(context.move().progress(m, age)).multiply(1.35).add(0, .8, 0);
                        for (int i = 0; i < XenoDigits.COUNT; i++)
                        {
                            if (age < hookAt(m, i) || age > peelAt(m, i))
                            {
                                continue;
                            }
                            Vec3d p = context.pad(hand, age, i);
                            if (i == 2)
                            {
                                center = p;
                            }
                            context.contact(p, p.add(0, 3 * HAND_SCALE, 0), m.radius() * HAND_SCALE, 12, push, null);
                            context.particles(ParticleTypes.SQUID_INK, p.add(0, .4, 0), 3, .24, .4, .24, .1);
                            context.clearColumn(p, 6);
                            context.dislodge(p.add(0, -.28, 0), context.random() < .2 ? push.multiply(.55) : null);
                        }
                        return center;
                    }
                );
            }
            return Step.CONTINUE;
        }
    }
}
