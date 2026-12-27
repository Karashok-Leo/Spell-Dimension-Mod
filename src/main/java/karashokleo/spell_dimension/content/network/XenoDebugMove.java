package karashokleo.spell_dimension.content.network;

import net.minecraft.text.Text;

public enum XenoDebugMove
{
    EYE_ROAM("EYE_ROAM"),
    EYE_STARE("EYE_STARE"),
    EYE_BEAM("EYE_BEAM"),
    EYE_BLINK_BURST("EYE_BLINK_BURST"),
    HOVER("HOVER"),
    SLAM("SLAM"),
    SWEEP("SWEEP"),
    PALM_SLAP("PALM_SLAP"),
    GRAB("GRAB"),
    FINGER_SLASH("FINGER_SLASH"),
    PALM_LASER("PALM_LASER"),
    CLAW_DRAG("CLAW_DRAG");

    private final Text displayName;

    XenoDebugMove(String displayName)
    {
        this.displayName = Text.literal(displayName);
    }

    public Text displayName()
    {
        return displayName;
    }
}
