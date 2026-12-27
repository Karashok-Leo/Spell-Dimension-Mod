package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.XenoMotion;
import karashokleo.spell_dimension.content.entity.xeno.XenoTimeline;
import karashokleo.spell_dimension.content.entity.xeno.XenoVisual;
import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

public final class EyeBlinkBurstMove implements XenoMove.Eye
{
    private static final Rules RULES = new Rules(10, XenoMoves.EYE_TICKS, XenoMoves.EYE_WEIGHT, false, true, 3, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoTimeline timeline(int ticks)
    {
        return XenoTimeline.standard(ticks).wave(ticks);
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        XenoMotion m = frame.state().motion();
        output.ground(frame, m.radius());
        output.waveTicks = m.timeline().lastActive() - m.timeline().impact();
        if (frame.casting())
        {
            output.lid *= 1 - ease((output.strikeAge + 8) / 4) * ease((1 - output.strikeAge) / 3);
            output.heat = (float) ease(1 - Math.abs(output.strikeAge - 2) / 7);
        }
    }

    @Override
    public Execution createExecution()
    {
        return new Cast();
    }

    private static final class Cast implements Execution
    {
        private Vec3d landing;

        @Override
        public Step tick(MoveContext context, int time)
        {
            XenoMotion m = context.snapshot().motion();
            if (m.timeline().active(time))
            {
                Vec3d pupil = context.eye(time).pupil();
                if (time == m.timeline().impact())
                {
                    landing = context.impact(pupil, m.a());
                }
                context.wave(time, landing, m.radius(), 8, 2.4, .84, pupil);
            }
            return Step.CONTINUE;
        }
    }
}
