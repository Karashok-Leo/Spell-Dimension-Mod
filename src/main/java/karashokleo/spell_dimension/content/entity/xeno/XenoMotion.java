package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.SharedConstants;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

public record XenoMotion(boolean sky, boolean hand, boolean tracksFocus, long openedAt, long start, int ticks, float radius, Vec3d a, Vec3d b, Vec3d c, int target, int entry, long closing, int exit, XenoTimeline timeline)
{
    public static final Vec3d GRIP = new Vec3d(.05, 5.65, 3.72);
    public static final double EMITTER_HEIGHT = 4.7;
    // Width at the knuckles is 10.72 model units.
    public static final double HAND_SCALE = 1.47;
    public static final Vec3d DOWN = new Vec3d(0, -1, 0);
    private static final Vec3d RIGHT = new Vec3d(1, 0, 0);
    public static final Vec3d WIDE = new Vec3d(.9931, .11822, 0);
    public static final Vec3d HIGH = new Vec3d(-.0644, .5414, .8383);
    // Centre ray orthogonal to the two sky atlas axes.
    public static final Vec3d SKY_RAY = HIGH.crossProduct(WIDE).normalize();

    protected XenoMotion redirect(XenoOrder order)
    {
        return new XenoMotion(sky, hand, tracksFocus, openedAt, start, ticks, radius, order.a(), order.b(), order.c(), order.target(), entry, closing, exit, timeline);
    }

    public long closeAt()
    {
        return closing + (sky ? 0 : exit);
    }

    protected XenoMotion interrupt(long now, int duration)
    {
        if (now >= closing)
        {
            return this;
        }
        return new XenoMotion(sky, hand, tracksFocus, openedAt, start, ticks, radius, a, b, c, target, entry, now, sky ? XenoSnapshot.CLOSE : duration, timeline);
    }

    public static double ease(double x)
    {
        x = MathHelper.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    public double open(double age)
    {
        double now = start + age;
        double rise = ease((Math.min(now, closing) - openedAt) / (sky ? entry : XenoSnapshot.WORLD_RISE));
        return rise * ease(1 - (now - closeAt()) / XenoSnapshot.CLOSE);
    }

    public double linearProgress(double age)
    {
        return MathHelper.clamp((age - timeline.begin()) / (timeline.end() - timeline.begin()), 0, 1);
    }

    public Vec3d path(double t)
    {
        return a.lerp(b, t).lerp(b.lerp(c, t), t);
    }

    public Vec3d tangent(double t)
    {
        Vec3d d = b.subtract(a).lerp(c.subtract(b), t).multiply(1, 0, 1);
        if (d.lengthSquared() < .0001)
        {
            d = c.subtract(a).multiply(1, 0, 1);
        }
        return d.lengthSquared() < .0001 ? RIGHT : d.normalize();
    }

    // A drag can stop and double back. Ease the wrist through neutral as
    // velocity vanishes, keeping the unit tangent for grooves and knockback.
    public Vec3d lean(double t)
    {
        Vec3d from = b.subtract(a).multiply(1, 0, 1);
        Vec3d to = c.subtract(b).multiply(1, 0, 1);
        Vec3d velocity = from.lerp(to, t);
        double speed = Math.hypot(velocity.length(), .16 * from.distanceTo(to));
        return velocity.multiply(1 / Math.max(.01, speed));
    }

    public double seconds(double age)
    {
        return (start - openedAt + age) / SharedConstants.TICKS_PER_SECOND;
    }

    public record Pose(XenoArm arm, XenoArm.Frame frame, XenoArm.Angles angles, double fist, double sweep, double flat, double claw, double point, double cup, double pressure, double travel, double tuck)
    {
        public Vec3d wrist()
        {
            return arm.wrist();
        }

        public Vec3d down()
        {
            return frame.fingers();
        }

        public Vec3d across()
        {
            return frame.thumb().negate();
        }

        public Vec3d palm()
        {
            return frame.palm();
        }

        public Vec3d local(double x, double y, double z)
        {
            return wrist().add(frame.offset(new Vec3d(x, y, z)));
        }

        public Vec3d emitter()
        {
            return local(0, EMITTER_HEIGHT, 2.38);
        }

        // Between the inner palm (z=2.2) and the curled pads (z=5.3).
        // The mesh also places the opposing thumb and distal joints relative to this point.
        public Vec3d palmGripAnchor()
        {
            return local(GRIP.x, GRIP.y, GRIP.z);
        }

        public Vec3d aroundGrip(double x, double y, double z)
        {
            return local(GRIP.x + x, GRIP.y + y, GRIP.z + z);
        }
    }

    // Under a roof, search for a collision surface near the requested height.
    public static double floorHeight(World world, int x, int z, double reference)
    {
        BlockPos.Mutable pos = new BlockPos.Mutable(x, MathHelper.floor(reference), z);
        if (!XenoPlacement.isChunkLoaded(world, pos))
        {
            return Double.NEGATIVE_INFINITY;
        }
        int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
        int start = top > reference + 10 ? MathHelper.floor(reference) + 5 : top - 1;
        for (int y = start; y >= reference - 10 && y >= world.getBottomY(); y--)
        {
            pos.setY(y);
            VoxelShape shape = world.getBlockState(pos).getCollisionShape(world, pos);
            if (!shape.isEmpty())
            {
                return y + shape.getMax(Direction.Axis.Y);
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    protected static Vec3d surface(World world, Vec3d p)
    {
        double height = floorHeight(world, MathHelper.floor(p.x), MathHelper.floor(p.z), p.y);
        return height < p.y - 1.5 ? p : new Vec3d(p.x, height, p.z);
    }
}
