package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import static karashokleo.spell_dimension.content.entity.xeno.XenoSite.Space.*;

public final class XenoPlacement
{
    protected static final double DROP = 34;
    private static final int SITE_ATTEMPTS = 20;
    private static final int MIN_HEIGHT_CHANGE = 2;
    private static final Vec3d HAND_HEADING = XenoMotion.SKY_RAY.multiply(1, 0, 1).normalize();
    private static final Vec3d SKY_NORMAL = new Vec3d(-.24, -.87, -.43).normalize();

    public interface Geometry
    {
        Vec3d surface(Vec3d point);

        @Nullable
        Vec3d support(Vec3d point);

        boolean canFire(XenoSite site, Vec3d point);
    }

    public interface Landing
    {
        @Nullable
        XenoOrder.Path apply(Geometry view, XenoOrder order);
    }

    public interface Visibility
    {
        boolean clear(Geometry view, XenoSite site, XenoOrder order);
    }

    public record Sampling(float minAngle, float angleSpan, double minDistance, double distanceSpan, double minHeight, double heightSpan, double separation)
    {
    }

    public record Profile(XenoSite.Space space, Sampling sampling, Landing landing, Visibility visibility, boolean recheckSupport, @Nullable Identifier joinKey)
    {
        private static final Sampling EYE_SITE = new Sampling(.28f, .82f, 24, 6, 30, 14, 18);
        private static final Sampling HAND_SITE = new Sampling(.22f, .42f, 31, 8, 49, 11, 22);
        private static final Visibility CLEAR = (view, site, order) -> true;
        private static final Landing AIR = (view, order) -> new XenoOrder.Path(order.a(), order.b(), order.c());
        public static final Profile SKY = new Profile(XenoSite.Space.SKY, new Sampling(0, 0, 0, 0, 0, 0, 0), AIR, CLEAR, false, null);
        public static final Profile EYE = new Profile(XenoSite.Space.EYE, EYE_SITE, AIR, CLEAR, false, null);
        public static final Profile TRANSVERSE = new Profile(XenoSite.Space.EYE, EYE_SITE, AIR, (view, site, order) -> view.canFire(site, order.a()) && view.canFire(site, order.c()), false, null);
        public static final Profile HAND = new Profile(XenoSite.Space.HAND, HAND_SITE, (view, order) -> new XenoOrder.Path(view.surface(order.a()), view.surface(order.b()), view.surface(order.c())), CLEAR, false, null);
        public static final Profile STRAIGHT = new Profile(
            XenoSite.Space.HAND,
            HAND_SITE,
            (view, order) ->
            {
                Vec3d a = view.surface(order.a()), c = view.surface(order.c());
                return new XenoOrder.Path(a, a.lerp(c, .5), c);
            },
            CLEAR,
            false,
            null
        );
        public static final Profile DROP = new Profile(
            XenoSite.Space.HAND,
            HAND_SITE,
            (view, order) ->
            {
                Vec3d contact = view.support(order.a());
                return contact == null ? null : new XenoOrder.Path(contact);
            },
            CLEAR,
            true,
            null
        );
    }

    protected enum Failure
    {
        NO_SUPPORT, UNLOADED, UNREACHABLE, BLOCKED
    }

    protected record Plan(XenoOrder order, XenoSite site, @Nullable Vec3d clearingPoint, boolean join)
    {
    }

    protected record Result(@Nullable Plan plan, @Nullable Failure failure)
    {
    }

    private final XenoEntity boss;
    private final ServerWorld world;
    private XenoSite previous;

    private final Geometry geometry = new Geometry()
    {
        @Override
        public Vec3d surface(Vec3d point)
        {
            return XenoMotion.surface(world, point);
        }

        @Override
        public Vec3d support(Vec3d point)
        {
            if (!loaded(point))
            {
                return null;
            }
            BlockHitResult hit = world.raycast(new RaycastContext(point.add(0, DROP, 0), point.add(0, -DROP - .01, 0), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, boss));
            return hit.getType() == HitResult.Type.BLOCK && !hit.isInsideBlock() ? hit.getPos() : null;
        }

        @Override
        public boolean canFire(XenoSite site, Vec3d point)
        {
            Vec3d pupil = XenoEyeGeometry.at(site, point).pupil();
            return loaded(new Box(pupil, point)) && XenoEyeSight.impact(boss, pupil, point).squaredDistanceTo(point) < .01;
        }
    };

    protected XenoPlacement(XenoEntity boss, ServerWorld world)
    {
        this.boss = boss;
        this.world = world;
    }

    @Nullable
    protected XenoOrder ground(XenoOrder order)
    {
        XenoOrder.Path path = order.move().placement().landing().apply(geometry, order);
        return path == null ? null : new XenoOrder(order.move(), path, order.radius(), order.ticks(), order.target());
    }

    protected Result place(XenoOrder order, Vec3d heading, @Nullable Vec3d clearingPoint, @Nullable XenoSnapshot joining, @Nullable XenoMove joiningMove)
    {
        Profile profile = order.move().placement();
        if (profile.space() == SKY)
        {
            return new Result(new Plan(order, new XenoSite(SKY, boss.getPos(), SKY_NORMAL), null, false), null);
        }
        if (!loaded(order))
        {
            return new Result(null, Failure.UNLOADED);
        }
        order = ground(order);
        if (order == null)
        {
            return new Result(null, Failure.NO_SUPPORT);
        }
        if (joining != null && joiningMove != null && profile.joinKey() != null && profile.joinKey().equals(joiningMove.placement().joinKey()) && profile.space() == joining.site().space())
        {
            Plan plan = new Plan(order, joining.site(), clearingPoint, true);
            if (clear(plan))
            {
                return new Result(plan, null);
            }
        }
        Vec3d p = order.midpoint();
        boolean eye = profile.space() == EYE;
        Sampling sample = profile.sampling();
        int side = world.random.nextBoolean() ? 1 : -1;
        Failure failure = Failure.UNREACHABLE;
        for (int i = 0; i < SITE_ATTEMPTS; i++, side = -side)
        {
            float angle = side * (sample.minAngle() + sample.angleSpan() * world.random.nextFloat());
            double distance = sample.minDistance() + sample.distanceSpan() * world.random.nextDouble();
            double height = sample.minHeight() + sample.heightSpan() * world.random.nextDouble();
            Vec3d offset = (eye ? heading : HAND_HEADING).rotateY(angle).multiply(distance);
            Vec3d center = p.add(offset).add(0, height, 0);
            Vec3d normal = eye ? p.add(0, XenoEyeGeometry.EYE_HEIGHT, 0).subtract(center).normalize() : XenoMotion.SKY_RAY.negate();
            XenoSite site = new XenoSite(profile.space(), center, normal);
            if (previous != null && previous.space() == site.space())
            {
                Vec3d delta = previous.center().subtract(center);
                if (delta.horizontalLengthSquared() < sample.separation() * sample.separation() || Math.abs(delta.y) < MIN_HEIGHT_CHANGE)
                {
                    continue;
                }
            }
            Plan plan = new Plan(order, site, clearingPoint, false);
            failure = check(plan);
            if (failure == null)
            {
                return new Result(plan, null);
            }
        }
        return new Result(null, failure);
    }

    protected void opened(Plan plan)
    {
        if (plan.site().space() != SKY)
        {
            previous = plan.site();
        }
    }

    protected boolean clear(Plan plan)
    {
        return plan.site().space() == SKY || check(plan) == null;
    }

    @Nullable
    private Failure check(Plan plan)
    {
        XenoSite site = plan.site();
        XenoOrder order = plan.order();
        boolean hand = site.space() == HAND;
        if (!reachable(site, order))
        {
            return Failure.UNREACHABLE;
        }
        Vec3d target = order.midpoint();
        Vec3d eyes = target.add(0, XenoEyeGeometry.EYE_HEIGHT, 0);
        Vec3d source = hand ? site.center() : XenoEyeGeometry.at(site, target).pupil();
        if (!loaded(order) || !loaded(new Box(source, eyes)))
        {
            return Failure.UNLOADED;
        }
        if (XenoEyeSight.impact(boss, source, eyes).squaredDistanceTo(eyes) >= .01 || !hand && !geometry.canFire(site, target) || !order.move().placement().visibility().clear(geometry, site, order))
        {
            return Failure.BLOCKED;
        }
        // Check the whole oriented slit and its recessed throat without
        // requiring a large empty axis-aligned cube on diagonal approaches.
        double width = hand ? XenoArm.HALF_WIDTH : XenoEyeGeometry.HALF_WIDTH;
        double height = hand ? XenoArm.HALF_HEIGHT : XenoEyeGeometry.HALF_HEIGHT;
        Vec3d right = site.right();
        Vec3d up = site.normal().crossProduct(right);
        int strips = (int) Math.ceil(width / 2);
        for (int i = -strips; i <= strips; i++)
        {
            double x = (double) i / strips;
            Vec3d strip = site.center().add(right.multiply(x * width));
            Vec3d half = up.multiply(height * Math.sqrt(1 - x * x));
            Box opening = new Box(strip.subtract(half), strip.add(half)).expand(1.2).stretch(site.normal().multiply(-6));
            if (!loaded(opening))
            {
                return Failure.UNLOADED;
            }
            if (!world.isSpaceEmpty(boss, opening))
            {
                return Failure.BLOCKED;
            }
        }
        return null;
    }

    protected static boolean reachable(XenoSite site, XenoOrder order)
    {
        if (site.space() != HAND)
        {
            return true;
        }
        double reach = XenoArm.UPPER_LENGTH + XenoArm.FOREARM_LENGTH;
        Vec3d mouth = site.center();
        return mouth.squaredDistanceTo(order.a()) <= reach * reach && mouth.squaredDistanceTo(order.b()) <= reach * reach && mouth.squaredDistanceTo(order.c()) <= reach * reach;
    }

    private boolean loaded(Box bounds)
    {
        BlockPos min = BlockPos.ofFloored(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos max = BlockPos.ofFloored(bounds.maxX, bounds.maxY, bounds.maxZ);
        return world.getWorldBorder().contains(min) && world.getWorldBorder().contains(max) && world.isRegionLoaded(min, max);
    }

    protected boolean loaded(XenoOrder order)
    {
        return loaded(order.a()) && loaded(order.b()) && loaded(order.c());
    }

    protected static boolean isChunkLoaded(World world, BlockPos pos)
    {
        return world.isChunkLoaded(ChunkSectionPos.getSectionCoord(pos.getX()), ChunkSectionPos.getSectionCoord(pos.getZ()));
    }

    private boolean loaded(Vec3d point)
    {
        BlockPos pos = BlockPos.ofFloored(point);
        return isChunkLoaded(world, pos) && world.getWorldBorder().contains(pos);
    }
}
