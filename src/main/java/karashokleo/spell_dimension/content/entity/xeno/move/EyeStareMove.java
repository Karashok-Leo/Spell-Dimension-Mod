package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.XenoMotion;
import karashokleo.spell_dimension.content.entity.xeno.XenoTimeline;
import karashokleo.spell_dimension.content.entity.xeno.XenoVisual;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

public final class EyeStareMove implements XenoMove.Eye
{
    private static final Rules RULES = new Rules(4, XenoMoves.EYE_TICKS, XenoMoves.EYE_WEIGHT, false, true, 1, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoTimeline timeline(int ticks)
    {
        XenoTimeline t = XenoTimeline.standard(ticks);
        int impact = Math.round(ticks * .72f);
        return new XenoTimeline(t.begin(), t.end(), impact, impact, impact);
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        XenoMotion m = frame.state().motion();
        double age = frame.age();
        output.ground(frame, m.radius());
        if (frame.casting())
        {
            output.heat = (float) (ease(age / 6) * ease((8 - output.strikeAge) / 8));
            output.lid *= 1 - .84 * ease((age - 1) / 2.4) * ease((7 - age) / 3.3);
        }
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
            if (time > m.timeline().impact())
            {
                return Step.CONTINUE;
            }
            Vec3d pupil = context.eye(time).pupil();
            Vec3d landing = context.impact(pupil, m.a());
            if (time < m.timeline().impact() && time % 5 == 0)
            {
                for (LivingEntity e : context.nearby(landing, m.radius(), 5))
                {
                    if (context.visible(pupil, e))
                    {
                        e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 12, 4));
                    }
                }
                if (time % 15 == 0)
                {
                    context.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 4, .5f + time / (float) m.timeline().impact());
                }
            }
            if (time == m.timeline().impact())
            {
                context.pulse(landing, m.radius(), 16, 1.25, 1, pupil);
                context.burst(landing, Math.min(4, m.radius() * .5f));
            }
            return Step.CONTINUE;
        }
    }
}
