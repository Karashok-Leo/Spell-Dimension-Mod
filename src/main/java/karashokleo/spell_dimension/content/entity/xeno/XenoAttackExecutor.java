package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.MoveContext;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.init.AllDamageTypes;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class XenoAttackExecutor implements MoveContext
{
    private final XenoEntity boss;
    private final ServerWorld world;
    private final XenoEyeSight sight;
    private final XenoMove move;
    private final int lock;
    private final Vec3d clearingPoint;
    private final Set<Integer> struck = new HashSet<>();
    private XenoSnapshot snapshot;
    private final XenoMove.Execution execution;
    private boolean connected;

    protected XenoAttackExecutor(XenoEntity boss, ServerWorld world, XenoMove move, XenoSnapshot snapshot, XenoEyeSight sight, int lock, @Nullable Vec3d clearingPoint)
    {
        this.boss = boss;
        this.world = world;
        this.move = move;
        this.snapshot = snapshot;
        execution = move.createExecution();
        this.sight = sight;
        this.lock = lock;
        this.clearingPoint = clearingPoint;
    }

    protected void redirect(XenoSnapshot state)
    {
        snapshot = state;
    }

    protected boolean connected()
    {
        return connected;
    }

    protected XenoMove.Step tick(int age)
    {
        if (age == 1)
        {
            execution.charge(this);
        }
        return execution.tick(this, age);
    }

    protected void stop(XenoMove.StopReason reason)
    {
        try
        {
            execution.stop(this, reason);
        } finally
        {
            setHolding(false);
        }
    }

    @Override
    public XenoMove move()
    {
        return move;
    }

    @Override
    public XenoSnapshot snapshot()
    {
        return snapshot;
    }

    @Override
    public Vec3d aim(double age)
    {
        return boss.aim(move, snapshot, age);
    }

    @Override
    public XenoMotion.Pose pose(double age)
    {
        return XenoHandRig.solve((XenoMove.Hand) move, snapshot.motion(), snapshot.site().origin(), age);
    }

    @Override
    public XenoEyeGeometry eye(double age)
    {
        return boss.eye((XenoMove.Eye) move, snapshot, age);
    }

    @Override
    public Vec3d impact(Vec3d from, Vec3d to)
    {
        return boss.impact(from, to);
    }

    @Override
    public boolean visible(Vec3d from, LivingEntity target)
    {
        return sight.visible(from, target);
    }

    @Override
    public Vec3d pad(XenoMotion.Pose hand, double age, int digit)
    {
        return XenoDigits.digit(digit).plant(world, ((XenoMove.Hand) move).contact(snapshot.motion(), age, digit), hand, digit).pad();
    }

    @Override
    public void resetHits()
    {
        struck.clear();
    }

    @Override
    public void markConnected(LivingEntity target)
    {
        if (target.getId() == lock)
        {
            connected = true;
        }
    }

    @Nullable
    @Override
    public LivingEntity held(int id)
    {
        return world.getEntityById(id) instanceof LivingEntity e && affected(e) && boss.canEngage(e) ? e : null;
    }

    @Override
    public void setHolding(boolean holding)
    {
        boss.setHolding(holding);
    }

    @Override
    public void moveHeld(LivingEntity target, Vec3d point, Vec3d velocity)
    {
        target.requestTeleport(point.x, point.y, point.z);
        target.setVelocity(velocity);
        target.velocityModified = true;
        target.fallDistance = 0;
    }

    @Override
    public void sound(SoundEvent sound, float volume, float pitch)
    {
        boss.playSound(sound, volume, pitch);
    }

    @Override
    public void particles(ParticleEffect effect, Vec3d p, int count, double x, double y, double z, double speed)
    {
        if (XenoPlacement.isChunkLoaded(world, BlockPos.ofFloored(p)))
        {
            world.spawnParticles(effect, p.x, p.y, p.z, count, x, y, z, speed);
        }
    }

    @Override
    public double random()
    {
        return world.random.nextDouble();
    }

    @Override
    public void dislodge(Vec3d point, @Nullable Vec3d velocity)
    {
        BlockPos pos = BlockPos.ofFloored(point);
        if (world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING) && XenoPlacement.isChunkLoaded(world, pos))
        {
            BlockState state = world.getBlockState(pos);
            if (loose(state) && breakable(pos, state))
            {
                if (velocity == null)
                {
                    world.breakBlock(pos, false, boss);
                } else
                {
                    FallingBlockEntity.spawnFromBlock(world, pos, state).setVelocity(velocity);
                }
            }
        }
    }

    @Override
    public void clearColumn(Vec3d point, int height)
    {
        if (clearingPoint != null && world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))
        {
            BlockPos foot = BlockPos.ofFloored(point.x, clearingPoint.y, point.z);
            for (int h = 0; h < height; h++)
            {
                clearTerrain(foot.up(h));
            }
        }
    }

    private static boolean affected(LivingEntity e)
    {
        return e.isAlive() && !e.isSpectator() && !(e instanceof PlayerEntity player && player.isCreative());
    }

    @Override
    public boolean strike(LivingEntity target, float base)
    {
        if (target.isBlocking())
        {
            if (target instanceof PlayerEntity player)
            {
                player.disableShield(true);
            } else
            {
                target.clearActiveItem();
            }
        }
        RegistryEntry<DamageType> type = world.getRegistryManager().get(RegistryKeys.DAMAGE_TYPE).entryOf(AllDamageTypes.XENO);
        boolean hit = target.damage(new DamageSource(type, boss), base + target.getMaxHealth() * .10f);
        if (hit)
        {
            markConnected(target);
        }
        return hit;
    }

    @Override
    public List<LivingEntity> nearby(Vec3d p, double radius, double height)
    {
        return world.getEntitiesByClass(LivingEntity.class, Box.of(p, 2 * radius, 2 * height, 2 * radius), e -> affected(e) && e.getPos().subtract(p).horizontalLengthSquared() <= radius * radius);
    }

    @Override
    public void pulse(Vec3d p, double radius, float damage, double force, double up, @Nullable Vec3d pupil)
    {
        for (LivingEntity e : nearby(p, radius, Math.min(8, radius)))
        {
            if (pupil != null && !sight.visible(pupil, e) || !struck.add(e.getId()))
            {
                continue;
            }
            Vec3d dir = e.getPos().subtract(p).multiply(1, 0, 1).normalize();
            if (!strike(e, damage))
            {
                continue;
            }
            e.addVelocity(dir.x * force, up, dir.z * force);
            e.velocityModified = true;
        }
    }

    private static boolean loose(BlockState block)
    {
        return block.isIn(BlockTags.DIRT) || block.isIn(BlockTags.SAND) || block.isIn(BlockTags.BASE_STONE_OVERWORLD);
    }

    private boolean breakable(BlockPos pos, BlockState state)
    {
        return !state.hasBlockEntity() && !state.isIn(BlockTags.WITHER_IMMUNE) && !state.isIn(BlockTags.DRAGON_IMMUNE) && state.getHardness(world, pos) >= 0;
    }

    private void clearTerrain(BlockPos pos)
    {
        if (!XenoPlacement.isChunkLoaded(world, pos))
        {
            return;
        }
        BlockState block = world.getBlockState(pos);
        if (breakable(pos, block) && (loose(block) || block.isIn(BlockTags.PLANKS) || block.isIn(BlockTags.LOGS) || block.isIn(BlockTags.LEAVES) || block.isIn(BlockTags.STONE_BRICKS) || block.isIn(BlockTags.WALLS) || block.isOf(Blocks.COBBLESTONE)))
        {
            world.breakBlock(pos, false, boss);
        }
    }

    @Override
    public void contact(Vec3d from, Vec3d to, double radius, float damage, Vec3d impulse, @Nullable Vec3d source)
    {
        for (LivingEntity target : world.getEntitiesByClass(LivingEntity.class, new Box(from, to).expand(radius), e -> affected(e) && !struck.contains(e.getId())))
        {
            Box box = target.getBoundingBox().expand(radius);
            if (!box.contains(from) && box.raycast(from, to).isEmpty())
            {
                continue;
            }
            if (source != null && !sight.visible(source, target))
            {
                continue;
            }
            if (strike(target, damage))
            {
                struck.add(target.getId());
                target.addVelocity(impulse.x, impulse.y, impulse.z);
                target.velocityModified = true;
            }
        }
    }

    @Override
    public void burst(Vec3d p, float power)
    {
        BlockPos center = BlockPos.ofFloored(p);
        if (!XenoPlacement.isChunkLoaded(world, center))
        {
            return;
        }
        // Damage is resolved by the strike. This burst affects terrain and particles.
        if (world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))
        {
            int radius = MathHelper.ceil(power);
            for (BlockPos pos : BlockPos.iterate(center.add(-radius, -1, -radius), center.add(radius, radius, radius)))
            {
                if (!pos.isWithinDistance(p, power))
                {
                    continue;
                }
                clearTerrain(pos);
            }
        }
        world.spawnParticles(ParticleTypes.EXPLOSION, p.x, p.y + .45, p.z, 1, .16, .14, .16, .01);
        world.spawnParticles(ParticleTypes.REVERSE_PORTAL, p.x, p.y + .3, p.z, 8, 1.1, .3, 1.1, .12);
    }
}
