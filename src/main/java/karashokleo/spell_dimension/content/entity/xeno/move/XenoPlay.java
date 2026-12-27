package karashokleo.spell_dimension.content.entity.xeno.move;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;

public sealed interface XenoPlay
{
    int MIN_TICKS = 20;
    int MAX_TICKS = 1200;
    int MIN_RADIUS = 1;
    int MAX_RADIUS = 16;
    int PATH_RANGE = 128;
    int PATH_RANGE_SQUARED = PATH_RANGE * PATH_RANGE;

    enum Mode
    {
        ONCE, LOOP
    }

    record At(Vec3d point, float radius, int ticks) implements XenoPlay
    {
    }

    record Curve(Vec3d from, Vec3d control, Vec3d to, float radius, int ticks) implements XenoPlay
    {
    }

    record Follow(LivingEntity target, float radius, int ticks) implements XenoPlay
    {
    }

    record Locked(Mode mode) implements XenoPlay
    {
    }

    static At at(Vec3d point, float radius, int ticks)
    {
        return new At(point, radius, ticks);
    }

    static Curve curve(Vec3d from, Vec3d control, Vec3d to, float radius, int ticks)
    {
        return new Curve(from, control, to, radius, ticks);
    }

    static Follow follow(LivingEntity target, float radius, int ticks)
    {
        return new Follow(target, radius, ticks);
    }

    static Locked once()
    {
        return new Locked(Mode.ONCE);
    }

    static Locked loop()
    {
        return new Locked(Mode.LOOP);
    }

    static boolean valid(float radius, int ticks)
    {
        return ticks >= MIN_TICKS && ticks <= MAX_TICKS && radius >= MIN_RADIUS && radius <= MAX_RADIUS;
    }
}
