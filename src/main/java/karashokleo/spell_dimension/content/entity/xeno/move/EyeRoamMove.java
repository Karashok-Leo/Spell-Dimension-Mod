package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.XenoMotion;
import karashokleo.spell_dimension.content.entity.xeno.XenoPlacement;
import karashokleo.spell_dimension.content.entity.xeno.XenoSnapshot;
import karashokleo.spell_dimension.content.entity.xeno.XenoVisual;
import net.minecraft.util.math.Vec3d;

public final class EyeRoamMove implements XenoMove.Eye
{
    private static final Rules RULES = new Rules(1, 64, 0, false, true, 0, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoPlacement.Profile placement()
    {
        return XenoPlacement.Profile.SKY;
    }

    @Override
    public Vec3d aim(XenoMotion m, Vec3d focus, double age)
    {
        return focus;
    }

    @Override
    public Vec3d gaze(XenoSnapshot snapshot, Vec3d aim, double age)
    {
        double t = snapshot.motion().seconds(age);
        Vec3d right = snapshot.site().right();
        Vec3d up = snapshot.site().normal().crossProduct(right);
        double x = 14 * Math.sin(.91 * t) + 4 * Math.sin(1.7 * t);
        double y = 6 * Math.sin(.63 * t) - 2 * Math.sin(1.41 * t);
        return snapshot.motion().a().add(right.multiply(x)).add(up.multiply(y));
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.lid = 1;
    }

    @Override
    public Execution createExecution()
    {
        return new Idle();
    }
}
