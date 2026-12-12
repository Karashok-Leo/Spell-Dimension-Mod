package karashokleo.spell_dimension.content.entity;

import karashokleo.spell_dimension.api.SpellImpactEvents;
import karashokleo.spell_dimension.init.AllEntities;
import karashokleo.spell_dimension.util.DamageUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.spell_engine.api.spell.SpellInfo;
import net.spell_engine.utils.TargetHelper;
import net.spell_power.api.SpellSchools;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class SingularityEntity extends Entity
{
    public static final int FORMATION = 24;
    public static final int COLLAPSE = 94;
    public static final int BURST = 106;
    public static final int LIFETIME = 130;
    public static final int PULL_RADIUS = 8;
    public static final int WAVE_RADIUS = 12;
    public static final float DAMAGE_FACTOR = 3.0F;

    private static final TrackedData<Long> START_TICK = DataTracker.registerData(SingularityEntity.class, TrackedDataHandlerRegistry.LONG);

    private final Set<UUID> hit = new HashSet<>();
    private LivingEntity caster;
    private SpellInfo spellInfo;

    public SingularityEntity(EntityType<?> type, World world)
    {
        super(type, world);
    }

    public SingularityEntity(LivingEntity caster, SpellInfo spellInfo)
    {
        this(AllEntities.SINGULARITY, caster.getWorld());
        this.caster = caster;
        this.spellInfo = spellInfo;
        dataTracker.set(START_TICK, getWorld().getTime());
    }

    @Override
    protected void initDataTracker()
    {
        dataTracker.startTracking(START_TICK, -1L);
    }

    // Local entity age starts at zero even for clients that first see the collapse.
    public float getEffectAge(float tickDelta)
    {
        long start = dataTracker.get(START_TICK);
        return start < 0 ? 0 : Math.max(0, getWorld().getTime() - start + tickDelta);
    }

    public static float waveRadius(float age)
    {
        float t = MathHelper.clamp((age - BURST) / (LIFETIME - BURST), 0, 1);
        return WAVE_RADIUS * t * (2 - t);
    }

    @Override
    public Box getVisibilityBoundingBox()
    {
        return getBoundingBox().expand(WAVE_RADIUS + 1);
    }

    @Override
    public void tick()
    {
        super.tick();
        if (getWorld().isClient())
        {
            return;
        }

        int time = (int) getEffectAge(0);
        if (time > LIFETIME || caster == null || !caster.isAlive() || caster.getWorld() != getWorld())
        {
            discard();
            return;
        }

        switch (time)
        {
            case 1 -> playSound(SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.8F, 0.55F);
            case FORMATION -> playSound(SoundEvents.BLOCK_BEACON_AMBIENT, 1.6F, 0.6F);
            case COLLAPSE -> playSound(SoundEvents.BLOCK_BEACON_DEACTIVATE, 2, 1.2F);
            case BURST -> playSound(SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 2, 0.65F);
        }

        if (time >= BURST)
        {
            shockwave(time);
            if (time == LIFETIME)
            {
                discard();
            }
        } else if (time >= FORMATION && time % 2 == 0)
        {
            pull(time);
        }
    }

    private List<LivingEntity> targets(float radius)
    {
        return getWorld().getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(radius), target ->
            target != caster && target.canTakeDamage() && target.isAttackable() && !hit.contains(target.getUuid()) &&
                target.getBoundingBox().getCenter().squaredDistanceTo(getPos()) <= radius * radius &&
                canAffect(target));
    }

    private boolean canAffect(LivingEntity target)
    {
        if (caster instanceof PlayerEntity player && target instanceof PlayerEntity other && !player.shouldDamagePlayer(other))
        {
            return false;
        }
        return TargetHelper.actionAllowed(TargetHelper.TargetingMode.AREA, TargetHelper.Intent.HARMFUL, caster, target) &&
            getWorld().raycast(new RaycastContext(getPos(), target.getBoundingBox().getCenter(),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this)).getType() == HitResult.Type.MISS;
    }

    private void pull(int time)
    {
        double strength = time < COLLAPSE ? 0.42 : 0.75;
        for (LivingEntity target : targets(PULL_RADIUS))
        {
            Vec3d delta = getPos().subtract(target.getBoundingBox().getCenter());
            Vec3d pull = delta.multiply(strength / Math.max(3, delta.length()));
            target.setVelocity(target.getVelocity().multiply(0.65).add(pull));
            target.velocityModified = true;
            target.fallDistance = 0;
        }
    }

    private void shockwave(int time)
    {
        List<Entity> affected = new ArrayList<>();
        for (LivingEntity target : targets(waveRadius(time)))
        {
            Vec3d outward = target.getBoundingBox().getCenter().subtract(getPos());
            if (outward.length() < waveRadius(time - 1) - 0.5F)
            {
                continue;
            }
            hit.add(target.getUuid());
            affected.add(target);
            float damage = (float) DamageUtil.calculateDamage(caster, SpellSchools.ARCANE, DAMAGE_FACTOR);
            DamageUtil.spellDamage(target, SpellSchools.ARCANE, caster, damage, false);
            target.setVelocity(outward.multiply(1, 0, 1).normalize().multiply(1.1).add(0, 0.4, 0));
            target.velocityModified = true;
        }
        if (!affected.isEmpty())
        {
            SpellImpactEvents.POST.invoker().invoke(getWorld(), caster, affected, spellInfo);
        }
    }

    // A cast is transient. Its type disables saving and summoning.
    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt)
    {
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt)
    {
    }
}
