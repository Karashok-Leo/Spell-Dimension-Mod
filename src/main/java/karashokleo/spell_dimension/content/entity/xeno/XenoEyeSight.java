package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.Nullable;

import static karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay.PATH_RANGE;

/**
 * Only sky observation or explicit designation acquires a new target. A broken lock cannot chain.
 */
public final class XenoEyeSight
{
    protected static final int ENGAGE_RANGE = 104;
    private static final int MEMORY = 32;
    private final XenoEntity boss;
    private final ServerWorld world;
    private LivingEntity focus;
    private LivingEntity designated;
    private boolean paused;
    private Vec3d cycleCenter;
    private Vec3d seen;
    private Vec3d heading;
    private long seenAt;

    protected XenoEyeSight(XenoEntity boss, ServerWorld world)
    {
        this.boss = boss;
        this.world = world;
    }

    protected static Vec3d impact(XenoEntity boss, Vec3d source, Vec3d goal)
    {
        return boss.getWorld().raycast(ray(boss, source, goal)).getPos();
    }

    private static RaycastContext ray(XenoEntity boss, Vec3d from, Vec3d to)
    {
        return new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, boss);
    }

    protected boolean visible(Vec3d from, LivingEntity target)
    {
        return boss.canEngage(target) && clearSight(from, target);
    }

    private boolean clearSight(Vec3d from, LivingEntity target)
    {
        return world.raycast(ray(boss, from, target.getEyePos())).getType() == HitResult.Type.MISS;
    }

    protected void designate(@Nullable LivingEntity target)
    {
        paused = target == null;
        designated = target;
        focus = null;
        seen = null;
        observe(boss.getPos(), true);
    }

    protected void resume()
    {
        paused = false;
    }

    // A designated target survives temporary occlusion, even when there is no firing solution.
    @Nullable
    protected LivingEntity targetEntity()
    {
        return eligible(designated) ? designated : eligible(focus) ? focus : null;
    }

    protected void cycleCenter(@Nullable Vec3d center)
    {
        cycleCenter = center;
        if (center != null)
        {
            paused = false;
        }
    }

    private boolean eligible(@Nullable LivingEntity target)
    {
        if (target == null || !boss.canEngage(target, target == designated ? PATH_RANGE : ENGAGE_RANGE))
        {
            return false;
        }
        return !(target instanceof ServerPlayerEntity player) || target == designated || cycleCenter != null || !player.isCreative();
    }

    private boolean valid(Vec3d from, @Nullable LivingEntity target)
    {
        return eligible(target) && clearSight(from, target);
    }

    protected void observe(Vec3d from, boolean acquire)
    {
        checkLock(from);
        if (acquire && !paused && focus == null)
        {
            if (!eligible(designated))
            {
                designated = null;
            }
            if (designated != null)
            {
                if (clearSight(from, designated))
                {
                    focus = designated;
                }
            } else
            {
                Vec3d center = cycleCenter == null ? boss.getPos() : cycleCenter;
                for (ServerPlayerEntity player : world.getPlayers())
                {
                    if ((focus == null || player.squaredDistanceTo(center) < focus.squaredDistanceTo(center)) && valid(from, player))
                    {
                        focus = player;
                    }
                }
            }
        }
        if (focus != null)
        {
            remember();
        }
    }

    private void remember()
    {
        seen = focus.getPos();
        seenAt = world.getTime();
        heading = Vec3d.fromPolar(0, focus.getYaw());
    }

    // During closure a lost lock breaks the chain and memory expires normally.
    protected void checkLock(Vec3d from)
    {
        if (!valid(from, focus))
        {
            focus = null;
        }
    }

    protected boolean commit(Vec3d from)
    {
        if (seen == null || world.getTime() - seenAt > MEMORY || !valid(from, focus))
        {
            return false;
        }
        remember();
        return true;
    }

    @Nullable
    protected LivingEntity focus()
    {
        return focus;
    }

    protected int target()
    {
        return focus == null ? -1 : focus.getId();
    }

    @Nullable
    protected Vec3d lastSeen()
    {
        return seen;
    }

    protected Vec3d heading()
    {
        return heading;
    }
}
