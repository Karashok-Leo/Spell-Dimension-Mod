package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay;
import net.minecraft.entity.LivingEntity;

public interface XenoController
{
    void playMove(XenoMove move, XenoPlay play);

    void setTarget(LivingEntity target);

    void clearTarget();

    void resumeNormal();
}
