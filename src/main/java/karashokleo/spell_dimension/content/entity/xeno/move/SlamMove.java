package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.HAND_SCALE;
import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

public final class SlamMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(6, XenoMoves.HAND_TICKS, XenoMoves.HAND_WEIGHT, true, true, 5, null, 0);
    // Ulnar edge of the curled little finger, in hand-local model units.
    private static final Vec3d HAMMER_EDGE = new Vec3d(4.73, 8.38, 2.88);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoPlacement.Profile placement()
    {
        return XenoPlacement.Profile.DROP;
    }

    @Override
    public int tail(XenoMotion m)
    {
        return Math.min(18, m.ticks() - m.timeline().impact());
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
        XenoMotion m = frame.motion();
        XenoHandRig.Drop drop = frame.drop();
        double u = frame.age() / m.ticks();
        g.lead = ease(u / .29) * (1 - drop.recover());
        Vec3d forward = m.a().subtract(frame.opening().add(XenoArm.MOUTH)).multiply(1, 0, 1).normalize();
        g.drive = forward.add(0, .16 - .38 * drop.fall(), 0).normalize();
        g.weight = g.fist = ease(u / .36) * (1 - drop.recover());
        g.local = HAMMER_EDGE.multiply(drop.contact());
        g.anchor = drop.anchor().add(0, .34 * drop.bounce(), 0);
        g.clearance = .16;
        g.wrist = XenoArm.Frame::hammer;
    }

    private static double radius(XenoMotion m)
    {
        return m.radius() * HAND_SCALE;
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.hand(frame);
        XenoMotion m = frame.state().motion();
        output.ground(frame, radius(m));
    }

    @Override
    public Execution createExecution()
    {
        return new Cast();
    }

    private static final class Cast implements Execution
    {
        @Override
        public Step tick(MoveContext context, int time)
        {
            XenoMotion m = context.snapshot().motion();
            if (time == m.timeline().impact())
            {
                Vec3d center = m.a();
                float radius = (float) radius(m);
                context.pulse(center, radius, 18, 1.2, 1.32, null);
                for (int i = 0; i < radius * 5; i++)
                {
                    double angle = i * 2.4;
                    Vec3d radial = new Vec3d(Math.sin(angle), 0, Math.cos(angle));
                    Vec3d point = center.add(radial.multiply(radius * (.28 + .7 * context.random()))).add(0, -.35, 0);
                    context.dislodge(point, radial.multiply(.3 + .48 * context.random()).add(0, .5 + context.random() * .75, 0));
                }
                context.burst(center, Math.min(5, radius * .55f));
            }
            return Step.CONTINUE;
        }
    }
}
