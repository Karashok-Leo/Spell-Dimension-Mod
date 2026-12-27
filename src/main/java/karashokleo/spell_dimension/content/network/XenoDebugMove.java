package karashokleo.spell_dimension.content.network;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoMoves;

public enum XenoDebugMove
{
    EYE_ROAM(XenoMoves.EYE_ROAM),
    EYE_STARE(XenoMoves.EYE_STARE),
    EYE_BEAM(XenoMoves.EYE_BEAM),
    EYE_BLINK_BURST(XenoMoves.EYE_BLINK_BURST),
    HOVER(XenoMoves.HOVER),
    SLAM(XenoMoves.SLAM),
    SWEEP(XenoMoves.SWEEP),
    PALM_SLAP(XenoMoves.PALM_SLAP),
    GRAB(XenoMoves.GRAB),
    FINGER_SLASH(XenoMoves.FINGER_SLASH),
    PALM_LASER(XenoMoves.PALM_LASER),
    CLAW_DRAG(XenoMoves.CLAW_DRAG);

    public final XenoMove move;

    private XenoDebugMove(XenoMove move)
    {
        this.move = move;
    }
}
