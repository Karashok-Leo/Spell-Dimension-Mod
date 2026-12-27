package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.XenoHandRig;
import karashokleo.spell_dimension.content.entity.xeno.XenoVisual;

public final class HoverMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(1, 40, 0, false, true, 4, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
    }

    @Override
    public Execution createExecution()
    {
        return new Idle();
    }
}
