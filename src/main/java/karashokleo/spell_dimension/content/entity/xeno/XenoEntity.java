package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.SpellDimension;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay;
import karashokleo.spell_dimension.init.AllEntities;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Each tracker update carries the complete portal, motion, and generic sampled render frame.
 */
public final class XenoEntity extends Entity implements XenoController
{
    private static final TrackedData<NbtCompound> DOOR = DataTracker.registerData(XenoEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    private static final TrackedData<NbtCompound> FRAME = DataTracker.registerData(XenoEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    private static final TrackedData<Long> BIRTH = DataTracker.registerData(XenoEntity.class, TrackedDataHandlerRegistry.LONG);
    private static final TrackedData<Boolean> RETIRING = DataTracker.registerData(XenoEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    private Vec3d focus = Vec3d.ZERO;
    private Vec3d gaze = Vec3d.ZERO;
    private boolean held;
    private long nextWarning;
    private long frameTick;
    private XenoEncounter encounter;
    private XenoSnapshot current;
    private XenoRenderFrame prevFrame;
    private XenoRenderFrame currFrame;

    public XenoEntity(EntityType<?> type, World world)
    {
        super(type, world);
        noClip = true;
        setNoGravity(true);
    }

    public static XenoEntity spawn(ServerWorld world, Vec3d opening)
    {
        return create(world, opening, true, null, XenoEncounter::watch);
    }

    public static XenoEntity temporary(ServerWorld world, Vec3d opening, XenoMove move, XenoPlay play)
    {
        return create(world, opening, false, null, encounter -> encounter.playMove(move, play));
    }

    public static XenoEntity demonstration(ServerWorld world, Vec3d opening, Vec3d center, float radius, int ticks)
    {
        return create(world, opening, false, new XenoMoveSelector.Rotation(opening, center, radius, ticks), XenoEncounter::watch);
    }

    private static XenoEntity create(ServerWorld world, Vec3d opening, boolean combat, @Nullable XenoMoveSelector.Rotation rotation, Consumer<XenoEncounter> initialize)
    {
        XenoEntity boss = new XenoEntity(AllEntities.XENO, world);
        boss.setPosition(opening);
        boss.encounter = new XenoEncounter(boss, world, combat, rotation);
        initialize.accept(boss.encounter);
        if (boss.isRemoved())
        {
            return boss;
        }
        if (!world.spawnEntity(boss))
        {
            boss.clearEncounter();
            throw new IllegalStateException("Could not spawn xeno");
        }
        return boss;
    }

    private XenoEncounter encounter()
    {
        if (!(getWorld() instanceof ServerWorld world))
        {
            throw new IllegalStateException("Xeno control requires a server world");
        }
        if (encounter == null)
        {
            encounter = new XenoEncounter(this, world, true, null);
            encounter.watch();
        }
        return encounter;
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt)
    {
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt)
    {
    }

    public void clearEncounter()
    {
        if (encounter != null)
        {
            encounter.clear();
        }
    }

    @Override
    protected void initDataTracker()
    {
        dataTracker.startTracking(DOOR, new NbtCompound());
        dataTracker.startTracking(FRAME, new NbtCompound());
        dataTracker.startTracking(BIRTH, 0L);
        dataTracker.startTracking(RETIRING, false);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> key)
    {
        super.onTrackedDataSet(key);
        if (!getWorld().isClient)
        {
            return;
        }
        if (key == DOOR)
        {
            XenoSnapshot next;
            try
            {
                next = XenoSnapshot.unpack(dataTracker.get(DOOR));
            } catch (IllegalArgumentException e)
            {
                next = null;
                warnInvalid(e.getMessage());
            }
            if (current == null || next == null || next.castSeq() != current.castSeq())
            {
                prevFrame = null;
                currFrame = null;
            }
            current = next;
            if (current != null && currFrame == null)
            {
                applyFrame(dataTracker.get(FRAME));
            }
        } else if (key == FRAME && current != null)
        {
            applyFrame(dataTracker.get(FRAME));
        }
    }

    private void applyFrame(NbtCompound nbt)
    {
        XenoRenderFrame next;
        try
        {
            next = XenoRenderFrame.unpack(nbt, current.site().origin());
        } catch (IllegalArgumentException e)
        {
            warnInvalid(e.getMessage());
            return;
        }
        if (next == null || next.castSeq() != current.castSeq())
        {
            return;
        }
        if (currFrame == null || currFrame.castSeq() != next.castSeq())
        {
            prevFrame = next;
            currFrame = next;
        } else if (next.sampleTick() > currFrame.sampleTick())
        {
            prevFrame = currFrame;
            currFrame = next;
        } else
        {
            currFrame = next;
        }
        frameTick = getWorld().getTime();
    }

    private void warnInvalid(String message)
    {
        long now = getWorld().getTime();
        if (now >= nextWarning)
        {
            SpellDimension.LOGGER.warn("Discarding invalid xeno data for {}: {}", getId(), message);
            nextWarning = now + 200;
        }
    }

    protected void publish(XenoSnapshot next)
    {
        if (current == null)
        {
            dataTracker.set(BIRTH, getWorld().getTime());
        }
        current = next;
        dataTracker.set(DOOR, next.pack());
    }

    protected void publishFrame(@Nullable XenoMove move, long now)
    {
        if (current == null || move == null)
        {
            return;
        }
        XenoMotion m = current.motion();
        double age = now - m.start();
        boolean casting = age >= 0 && age < m.closing() - m.start();
        Vec3d aimPos = aim(move, current, age);
        Vec3d origin = current.site().origin();
        XenoMotion.Pose pose = null;
        XenoDigits.ContactData[] contacts = null;
        XenoEyeGeometry globe = null;
        Vec3d gazePos = null;
        if (m.hand())
        {
            XenoMove.Hand handMove = (XenoMove.Hand) move;
            pose = XenoHandRig.solve(handMove, m, origin, age);
            contacts = handMove.sampleContacts(m, pose, age);
        } else
        {
            gazePos = gazePos((XenoMove.Eye) move, current, aimPos, age);
            globe = XenoEyeGeometry.sample(current, age, gazePos);
        }
        XenoVisual.Frame frame = new XenoVisual.Frame(current, age, casting, aimPos, pose, globe, held);
        XenoVisual visual = new XenoVisual(frame);
        move.sampleVisual(frame, visual);
        dataTracker.set(FRAME, new XenoRenderFrame(now, current.castSeq(), age, gazePos, visual, pose, contacts).pack(origin));
    }

    @Nullable
    public XenoSnapshot snapshot()
    {
        return current;
    }

    @Nullable
    public XenoMotion motion()
    {
        return current == null ? null : current.motion();
    }

    @Nullable
    public XenoRenderFrame renderFrame(long worldTick, float tickDelta)
    {
        if (currFrame == null)
        {
            return null;
        }
        if (prevFrame == null || worldTick > frameTick)
        {
            return currFrame;
        }
        return XenoRenderFrame.lerp(prevFrame, currFrame, tickDelta);
    }

    protected void releaseGrip()
    {
        held = false;
    }

    protected void setHeldIds(int[] ids)
    {
        held = ids.length > 0;
    }

    protected void focus(Vec3d visible)
    {
        focus = visible.subtract(getPos());
    }

    protected Vec3d aim(XenoMove move, XenoSnapshot state, double age)
    {
        return move.aim(state.motion(), getPos().add(focus), age);
    }

    // The pupil follows the lock independently of the committed attack path.
    protected void lookAt(@Nullable LivingEntity target)
    {
        gaze = target == null ? Vec3d.ZERO : target.getEyePos().subtract(getPos());
    }

    private Vec3d gazePos(XenoMove.Eye move, XenoSnapshot state, Vec3d aimPos, double age)
    {
        return gaze.lengthSquared() == 0 ? move.gaze(state, aimPos, age) : getPos().add(gaze);
    }

    protected XenoEyeGeometry eye(XenoMove.Eye move, XenoSnapshot state, double age)
    {
        return XenoEyeGeometry.sample(state, age, gazePos(move, state, aim(move, state, age), age));
    }

    protected void setRetiring(boolean value)
    {
        dataTracker.set(RETIRING, value);
    }

    public double elapsed(double now)
    {
        return now - dataTracker.get(BIRTH);
    }

    public float atmosphere(double now)
    {
        double rise = XenoMotion.ease(elapsed(now) / XenoSnapshot.SKY_RISE);
        double fade = dataTracker.get(RETIRING) ? XenoMotion.ease((now - motion().closeAt()) / XenoSnapshot.CLOSE) : 0;
        return (float) (rise * (1 - fade));
    }

    public Vec3d impact(Vec3d source, Vec3d goal)
    {
        return XenoEyeSight.impact(this, source, goal);
    }

    @Override
    public void tick()
    {
        super.tick();
        // Vanilla summons bypass spawn() and only have their final position on the first tick.
        if (!getWorld().isClient)
        {
            encounter().tick();
        }
    }

    public boolean canEngage(LivingEntity target)
    {
        return canEngage(target, XenoPlay.PATH_RANGE);
    }

    protected boolean canEngage(LivingEntity target, int range)
    {
        return target.isAlive() && !target.isSpectator() && target.getWorld() == getWorld() && (!(target instanceof ServerPlayerEntity player) || !player.isDisconnected()) && squaredDistanceTo(target) <= range * range;
    }

    public boolean inCombat()
    {
        return encounter != null && encounter.inCombat();
    }

    public boolean hasTarget()
    {
        return inCombat() && encounter.hasTarget();
    }

    public void retire()
    {
        encounter().retire();
    }

    @Override
    public void playMove(XenoMove move, XenoPlay play)
    {
        encounter().playMove(move, play);
    }

    @Override
    public void setTarget(LivingEntity target)
    {
        encounter().setTarget(target);
    }

    @Override
    public void clearTarget()
    {
        encounter().clearTarget();
    }

    @Override
    public void resumeNormal()
    {
        encounter().resumeNormal();
    }
}
