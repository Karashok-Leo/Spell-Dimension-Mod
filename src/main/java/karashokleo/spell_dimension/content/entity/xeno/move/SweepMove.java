package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.List;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.HAND_SCALE;
import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

public final class SweepMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(3, XenoMoves.HAND_TICKS, XenoMoves.HAND_WEIGHT, true, true, 6, null, 0);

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
        return new XenoOrder.Path(p.add(-22, 0, -4), p.add(0, 0, 4), p.add(22, 0, -4));
    }

    @Override
    public Vec3d aim(XenoMotion m, Vec3d focus, double age)
    {
        return m.path(progress(m, age));
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
        XenoMotion m = frame.motion();
        double age = frame.age();
        int ticks = m.ticks();
        double t = frame.progress();
        double finish = frame.finish();
        double active = frame.active();
        Vec3d rest = frame.rest();
        Vec3d direction = m.lean(t);
        g.lead = .84 * ease(age / (.79 * m.timeline().begin()));
        Vec3d ahead = m.lean(Math.min(1, t + .13));
        g.drive = new Vec3d(.57, -.24, .78).subtract(ahead.multiply(.29)).normalize();
        g.sweep = active * (1 - .69 * finish);
        double coast = MathHelper.clamp((age - m.timeline().end()) / (ticks - m.timeline().end()), 0, 1);
        double runout = Math.min(4.2, 2 * m.b().distanceTo(m.c()) * (ticks - m.timeline().end()) / (m.timeline().end() - m.timeline().begin()) / 3);
        Vec3d edge = m.path(t).add(direction.multiply(runout * (1 - Math.pow(1 - coast, 3))));
        g.anchor = rest.lerp(edge.add(0, 6.25 * HAND_SCALE - 3.88 * finish, 0), active);
        g.local = new Vec3d(0, 6, 0).multiply(active);
        g.wrist = arm ->
        {
            Vec3d horizontal = arm.fingers().multiply(1, 0, 1);
            Vec3d along = direction.multiply(.32 * direction.dotProduct(horizontal));
            return arm.point(horizontal.add(along).add(arm.fingers().multiply(.18)).normalize(), 1.19 - .83 * finish);
        };
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.hand(frame);
        if (frame.casting())
        {
            output.ghosts = List.of(new XenoVisual.Ghost(.84, .105));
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
                    XenoTrace.STEP,
                    XenoTrace.INTERVAL,
                    XenoTrace.power(m.radius()),
                    (age, point) ->
                    {
                        XenoMotion.Pose hand = context.pose(age);
                        Vec3d push = m.tangent(context.move().progress(m, age)).multiply(2.1).add(0, .84, 0);
                        Vec3d prev = hand.wrist();
                        for (int i = 1; i <= 10; i++)
                        {
                            // The contact band extends 18 blocks from the wrist.
                            Vec3d sample = hand.wrist().subtract(hand.arm().forearm().fingers().multiply(1.8 * i));
                            context.contact(prev, sample, (m.radius() + .1 * i) * HAND_SCALE, 13, push, null);
                            prev = sample;
                        }
                        for (int row = -1; row <= 1; row++)
                        {
                            context.contact(hand.local(row * 3.6, 1, 0), hand.local(row * 3.6, 15, 1), m.radius() * HAND_SCALE, 16, push, null);
                        }
                        return point;
                    }
                );
            }
            return Step.CONTINUE;
        }
    }
}
