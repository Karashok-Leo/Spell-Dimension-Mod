package karashokleo.spell_dimension.content.spell;

import karashokleo.spell_dimension.content.entity.SingularityEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.spell_engine.api.spell.SpellInfo;

import java.util.List;

public class SingularitySpell
{
    public static void handle(World world, LivingEntity caster, List<Entity> targets, SpellInfo spellInfo)
    {
        if (world.isClient())
        {
            return;
        }

        Vec3d center = findCenter(caster, spellInfo.spell().range);
        SingularityEntity singularity = new SingularityEntity(caster, spellInfo);
        singularity.refreshPositionAndAngles(center.x, center.y, center.z, caster.getYaw(), 0);
        world.spawnEntity(singularity);
    }

    private static Vec3d findCenter(LivingEntity caster, float range)
    {
        Vec3d eye = caster.getEyePos();
        Vec3d end = eye.add(caster.getRotationVector().multiply(range));
        BlockHitResult block = raycast(caster, eye, end);
        Vec3d hit = block.getPos();
        EntityHitResult entity = ProjectileUtil.raycast(caster, eye, hit, new Box(eye, hit).expand(1),
            target -> target instanceof LivingEntity && target.canHit(), eye.squaredDistanceTo(hit));
        if (entity == null && block.getType() == HitResult.Type.MISS)
        {
            return hit;
        }

        // Keep the horizon clear of the hit face, without placing it beyond a low ceiling.
        Direction normal = entity == null ? block.getSide() : Direction.UP;
        Vec3d origin = entity == null ? hit : entity.getEntity().getPos();
        Vec3d center = origin.offset(normal, normal == Direction.UP ? 3.2 : 2);
        BlockHitResult obstruction = raycast(caster, origin.offset(normal, 0.01), center);
        return obstruction.getType() == HitResult.Type.MISS ? center : obstruction.getPos().offset(normal, -0.1);
    }

    private static BlockHitResult raycast(LivingEntity caster, Vec3d from, Vec3d to)
    {
        return caster.getWorld().raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE, caster));
    }
}
