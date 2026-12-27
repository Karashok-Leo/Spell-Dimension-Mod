package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import net.minecraft.util.math.Vec3d;

public record XenoOrder(XenoMove move, Vec3d a, Vec3d b, Vec3d c, float radius, int ticks, int target)
{
    public record Path(Vec3d a, Vec3d b, Vec3d c)
    {
        public Path(Vec3d point)
        {
            this(point, point, point);
        }

        public static Path line(Vec3d point, Vec3d half)
        {
            return new Path(point.subtract(half), point, point.add(half));
        }
    }

    protected XenoOrder(XenoMove move, Path path, float radius, int ticks, int target)
    {
        this(move, path.a(), path.b(), path.c(), radius, ticks, target);
    }

    protected Vec3d midpoint()
    {
        return a.lerp(c, .5).lerp(b, .5);
    }

    protected XenoOrder centered(Vec3d point)
    {
        Vec3d offset = point.subtract(midpoint());
        return new XenoOrder(move, a.add(offset), b.add(offset), c.add(offset), radius, ticks, target);
    }
}
