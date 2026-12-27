package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.util.math.Vec3d;

public final class EyeBeamMove implements XenoMove.Eye
{
    private static final Rules RULES = new Rules(1.25f, XenoMoves.EYE_TICKS, XenoMoves.EYE_WEIGHT, false, true, 2, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoPlacement.Profile placement()
    {
        return XenoPlacement.Profile.TRANSVERSE;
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
            return Eye.super.path(input);
        }
        Vec3d p = input.point();
        Vec3d heading = input.heading();
        return XenoOrder.Path.line(p, new Vec3d(heading.z, 0, -heading.x).multiply(3.6));
    }

    @Override
    public boolean tracksFocus(XenoOrder order)
    {
        return order.target() >= 0;
    }

    @Override
    public Vec3d aim(XenoMotion m, Vec3d focus, double age)
    {
        return m.tracksFocus() ? focus : m.path(progress(m, age));
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        if (frame.casting())
        {
            output.beam(frame, frame.globe().pupil());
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
                trace.beam(context, time, XenoTrace.INTERVAL, XenoTrace.power(m.radius()), age -> context.eye(age).pupil(), 15, .55);
            }
            return Step.CONTINUE;
        }
    }
}
