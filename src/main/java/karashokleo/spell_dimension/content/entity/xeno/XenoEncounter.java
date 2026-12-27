package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoMoves;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import static karashokleo.spell_dimension.content.entity.xeno.XenoSnapshot.Stage.*;

public final class XenoEncounter implements XenoController
{
    private static final int ABORT_TICKS = 24;
    private static final int SITE_RETRY_TICKS = 10;
    private static final Vec3d DEFAULT_HEADING = new Vec3d(0, 0, 1);
    private final XenoEntity boss;
    private final ServerWorld world;
    private final boolean combat;
    private final XenoPlacement placement;
    private final XenoEyeSight sight;
    private final XenoMoveSelector selector = new XenoMoveSelector();
    private XenoMoveSelector.Rotation rotation;
    private XenoAttackExecutor executor;
    private XenoOrder tracking;
    private XenoOrder pending;
    private XenoPlacement.Plan ready;
    private XenoMove activeMove;
    private XenoMove loop;
    private boolean ended;
    private boolean continuing;
    private boolean countMiss;
    private boolean chain;
    private boolean singleReady;

    protected XenoEncounter(XenoEntity boss, ServerWorld world, boolean combat, @Nullable XenoMoveSelector.Rotation rotation)
    {
        this.boss = boss;
        this.world = world;
        this.combat = combat;
        this.rotation = rotation;
        sight = new XenoEyeSight(boss, world);
        placement = new XenoPlacement(boss, world);
        if (rotation != null)
        {
            sight.cycleCenter(rotation.center);
        }
    }

    protected boolean inCombat()
    {
        return combat && !ended;
    }

    protected boolean hasTarget()
    {
        return sight.targetEntity() != null;
    }

    private boolean observing()
    {
        return combat || rotation != null || loop != null;
    }

    private void checkActive()
    {
        if (!world.getServer().isOnThread())
        {
            throw new IllegalStateException("Xeno control requires the server thread");
        }
        if (ended || boss.isRemoved())
        {
            throw new IllegalArgumentException("This xeno is retiring");
        }
    }

    private void reset()
    {
        pending = null;
        ready = null;
        singleReady = false;
        tracking = null;
        continuing = false;
        countMiss = false;
        chain = false;
        rotation = null;
        sight.cycleCenter(null);
        loop = null;
    }

    protected void clear()
    {
        ended = true;
        reset();
        stop(XenoMove.StopReason.UNLOADED);
    }

    protected void retire()
    {
        clearIntent();
        ended = true;
        withdraw(ABORT_TICKS);
    }

    private void clearIntent()
    {
        checkActive();
        reset();
        selector.resetMisses();
    }

    private boolean within(Vec3d p)
    {
        return p != null && boss.squaredDistanceTo(p) <= XenoPlay.PATH_RANGE_SQUARED;
    }

    private void validate(XenoOrder.Path path)
    {
        if (path == null || !within(path.a()) || !within(path.b()) || !within(path.c()))
        {
            throw new IllegalArgumentException("Expected a finite path within " + XenoPlay.PATH_RANGE + " blocks of the opening");
        }
    }

    private XenoMove.Input resolve(XenoMove move, XenoPlay play)
    {
        if (play instanceof XenoPlay.At at && within(at.point()))
        {
            return new XenoMove.Input(XenoMove.Kind.AT, at.point(), null, DEFAULT_HEADING, at.radius(), at.ticks(), -1);
        }
        if (play instanceof XenoPlay.Curve curve)
        {
            XenoOrder.Path path = new XenoOrder.Path(curve.from(), curve.control(), curve.to());
            validate(path);
            return new XenoMove.Input(XenoMove.Kind.CURVE, path.a().lerp(path.c(), .5).lerp(path.b(), .5), path, DEFAULT_HEADING, curve.radius(), curve.ticks(), -1);
        }
        if (play instanceof XenoPlay.Follow follow && follow.target() != null && resolveTarget(follow.target().getId()) == follow.target())
        {
            LivingEntity target = follow.target();
            return new XenoMove.Input(XenoMove.Kind.FOLLOW, target.getPos(), null, Vec3d.fromPolar(0, target.getYaw()), follow.radius(), follow.ticks(), target.getId());
        }
        if (play instanceof XenoPlay.Locked locked && locked.mode() != null && hasTarget())
        {
            LivingEntity target = sight.targetEntity();
            return new XenoMove.Input(XenoMove.Kind.LOCKED, target.getPos(), null, Vec3d.fromPolar(0, target.getYaw()), move.rules().radius(), move.rules().ticks(), target.getId());
        }
        throw new IllegalArgumentException("Invalid xeno request or target");
    }

    @Override
    public void playMove(XenoMove move, XenoPlay play)
    {
        checkActive();
        if (move == null)
        {
            throw new IllegalArgumentException("Expected a xeno move");
        }
        XenoMove.Input input = resolve(move, play);
        boolean repeat = play instanceof XenoPlay.Locked locked && locked.mode() == XenoPlay.Mode.LOOP;
        if (!XenoPlay.valid(input.radius(), input.ticks()) || !repeat && !selector.allowed(move, world.getTime()))
        {
            throw new IllegalArgumentException("Invalid radius, duration or cooldown");
        }
        XenoOrder.Path path = move.path(input);
        validate(path);
        XenoOrder order = new XenoOrder(move, path, input.radius(), input.ticks(), input.target());
        reset();
        XenoMotion current = boss.motion();
        if (repeat)
        {
            loop = move;
            selector.resetMisses();
            sight.designate(sight.targetEntity());
        }
        if (move.placement().space() == XenoSite.Space.SKY && (current == null || current.sky() && current.closing() > world.getTime()) && selector.allowed(move, world.getTime()))
        {
            begin(placement.place(order, input.heading(), null, null, null).plan());
            return;
        }
        if (!repeat)
        {
            pending = order;
        }
        if (current == null)
        {
            next(null);
        } else if (!current.sky() && (repeat || current.hand()))
        {
            withdraw(repeat ? ABORT_TICKS : current.entry());
        } else if (current.sky() && !repeat && current.closing() > world.getTime())
        {
            prepareSingle(null, null);
            if (ready != null)
            {
                withdraw(XenoSnapshot.CLOSE);
            } else
            {
                singleReady = false;
                if (observing())
                {
                    watch();
                } else
                {
                    retire();
                }
            }
        }
    }

    @Override
    public void setTarget(LivingEntity target)
    {
        if (!inCombat() || target == null || resolveTarget(target.getId()) != target)
        {
            throw new IllegalArgumentException("Expected a nearby target and a combat xeno");
        }
        clearIntent();
        sight.designate(target);
        XenoMotion m = boss.motion();
        if (m.sky() && m.closing() > world.getTime())
        {
            watch();
        } else if (m.hand())
        {
            withdraw(30);
        }
    }

    @Override
    public void clearTarget()
    {
        clearIntent();
        sight.designate(null);
        boss.lookAt(null);
        boss.focus(boss.getPos().add(0, -XenoSite.OPENING_HEIGHT, 0));
        resetDoor();
    }

    @Override
    public void resumeNormal()
    {
        clearIntent();
        sight.resume();
        resetDoor();
    }

    private void resetDoor()
    {
        XenoMotion m = boss.motion();
        if (m.sky() && world.getTime() < m.closing())
        {
            watch();
        } else if (!m.sky())
        {
            withdraw(ABORT_TICKS);
        }
    }

    protected void watch()
    {
        sight.observe(boss.getPos(), true);
        LivingEntity focus = sight.focus();
        Vec3d point = focus == null ? boss.getPos().add(0, -XenoSite.OPENING_HEIGHT, 0) : focus.getEyePos();
        XenoMove move = XenoMoves.watch();
        XenoMove.Input input = new XenoMove.Input(XenoMove.Kind.AT, point, null, DEFAULT_HEADING, move.rules().radius(), move.rules().ticks(), -1);
        begin(prepare(move, input, null, null, null).plan());
    }

    @Nullable
    private LivingEntity resolveTarget(int id)
    {
        return world.getEntityById(id) instanceof LivingEntity living && boss.canEngage(living) ? living : null;
    }

    private XenoPlacement.Result prepare(XenoMove move, XenoMove.Input input, @Nullable Vec3d clearingPoint, @Nullable XenoSnapshot joining, @Nullable XenoMove joiningMove)
    {
        XenoOrder order = new XenoOrder(move, move.path(input), input.radius(), input.ticks(), input.target());
        return placement.place(order, input.heading(), clearingPoint, joining, joiningMove);
    }

    private void prepareSingle(@Nullable XenoSnapshot joining, @Nullable XenoMove joiningMove)
    {
        XenoOrder order = pending;
        pending = null;
        singleReady = true;
        Vec3d heading = DEFAULT_HEADING;
        if (order.target() >= 0)
        {
            LivingEntity living = resolveTarget(order.target());
            if (living == null || !sight.visible(boss.getPos(), living))
            {
                return;
            }
            order = order.centered(living.getPos());
            heading = Vec3d.fromPolar(0, living.getYaw());
            if (!within(order.a()) || !within(order.b()) || !within(order.c()))
            {
                return;
            }
        }
        ready = placement.place(order, heading, null, joining, joiningMove).plan();
    }

    @Nullable
    private XenoPlacement.Plan select(XenoSnapshot state, @Nullable XenoSnapshot joining, @Nullable XenoMove joiningMove)
    {
        boolean sky = state.motion().sky();
        if (loop != null)
        {
            sight.observe(boss.getPos(), true);
            if (!selector.allowed(loop, world.getTime()) || !sight.commit(boss.getPos()) || sky && loop == activeMove)
            {
                return null;
            }
            return prepare(loop, XenoMoveSelector.locked(sight, loop.rules().radius(), loop.rules().ticks()), null, joining, joiningMove).plan();
        }
        if (!observing() || !sky && !chain || !sight.commit(state.site().center()))
        {
            return null;
        }
        if (rotation != null)
        {
            XenoMoves.Slot slot = rotation.next(sky);
            if (slot == null || slot.move() == XenoMoves.watch() || !selector.allowed(slot.move(), world.getTime()))
            {
                return null;
            }
            return prepare(slot.move(), XenoMoveSelector.locked(sight, Math.min(rotation.radius, slot.cap()), rotation.ticks), null, joining, joiningMove).plan();
        }
        return selector.choose(world, sight, boss.getPos(), (move, input, point) -> prepare(move, input, point, joining, joiningMove));
    }

    private void begin(XenoPlacement.Plan plan)
    {
        long now = world.getTime();
        XenoSnapshot previous = boss.snapshot();
        XenoMove previousMove = activeMove;
        activeMove = plan.order().move();
        XenoOrder order = plan.order();
        XenoSnapshot state = XenoSnapshot.create(
            plan.site(),
            activeMove.organ() == XenoMove.Organ.HAND,
            activeMove.tracksFocus(order),
            activeMove.timeline(order.ticks()),
            order.a(),
            order.b(),
            order.c(),
            order.radius(),
            order.ticks(),
            order.target(),
            now,
            observing(),
            previous,
            plan.join(),
            previousMove == activeMove
        );
        XenoMotion m = state.motion();
        if (previous == null || previous.castSeq() != state.castSeq())
        {
            placement.opened(plan);
            selector.opened(plan, now);
        }
        boss.publish(state);
        tracking = m.target() >= 0 && !m.sky() ? order : null;
        LivingEntity target = m.target() >= 0 ? resolveTarget(m.target()) : sight.focus();
        boss.focus(target != null && m.tracksFocus() ? target.getPos() : m.a());
        boss.setRetiring(!observing());
        boss.lookAt(m.hand() ? null : target);
        chain = false;
        continuing = true;
        countMiss = loop == null && m.hand() && activeMove.rules().countsMiss();
        if (!m.sky())
        {
            executor = new XenoAttackExecutor(boss, world, activeMove, state, sight, m.target() >= 0 ? m.target() : sight.target(), plan.clearingPoint());
        }
        boss.publishFrame(activeMove, now);
    }

    private void stop(XenoMove.StopReason reason)
    {
        if (executor != null)
        {
            XenoAttackExecutor current = executor;
            executor = null;
            tracking = null;
            chain = continuing && reason == XenoMove.StopReason.FINISHED && current.connected();
            if (countMiss)
            {
                selector.record(current.connected());
            }
            countMiss = false;
            current.stop(reason);
        }
    }

    private void withdraw(int ticks)
    {
        stop(ended ? XenoMove.StopReason.RETIRED : XenoMove.StopReason.INTERRUPTED);
        XenoSnapshot state = boss.snapshot();
        boss.setRetiring(ended || !observing() && pending == null && ready == null);
        XenoMotion m = state.motion().interrupt(world.getTime(), ticks);
        if (m != state.motion())
        {
            boss.publish(new XenoSnapshot(state.site(), m, state.castSeq()));
        }
    }

    private boolean valid(XenoPlacement.Plan plan)
    {
        XenoOrder order = plan.order();
        if (!selector.allowed(order.move(), world.getTime()) || !placement.clear(plan))
        {
            return false;
        }
        if (order.move().placement().recheckSupport() && !order.equals(placement.ground(order)))
        {
            return false;
        }
        if (order.target() < 0)
        {
            return true;
        }
        LivingEntity living = resolveTarget(order.target());
        return living != null && (singleReady || sight.targetEntity() == living) && sight.visible(plan.site().center(), living);
    }

    private void next(@Nullable XenoSnapshot state)
    {
        if (pending != null)
        {
            prepareSingle(null, null);
        }
        XenoPlacement.Plan plan = ready;
        ready = null;
        if (plan != null && !valid(plan))
        {
            plan = null;
        }
        if (plan == null && !singleReady && state != null)
        {
            plan = select(state, null, null);
        }
        singleReady = false;
        if (plan != null)
        {
            begin(plan);
        } else if (observing())
        {
            watch();
        } else
        {
            boss.discard();
        }
    }

    protected void tick()
    {
        XenoSnapshot state = boss.snapshot();
        XenoMotion m = state.motion();
        long now = world.getTime();
        if (ended)
        {
            if (now >= m.closeAt() + XenoSnapshot.CLOSE)
            {
                boss.discard();
            } else
            {
                boss.publishFrame(activeMove, now);
            }
            return;
        }
        if (loop != null && !hasTarget())
        {
            reset();
            if (!m.sky())
            {
                withdraw(ABORT_TICKS);
            }
            boss.publishFrame(activeMove, now);
            return;
        }
        if (executor != null && now >= m.closing())
        {
            stop(XenoMove.StopReason.FINISHED);
            if (activeMove.placement().joinKey() != null && now == m.closing())
            {
                if (pending != null)
                {
                    prepareSingle(state, activeMove);
                } else
                {
                    ready = select(state, state, activeMove);
                }
                if (ready != null && ready.join())
                {
                    if (valid(ready))
                    {
                        begin(ready);
                        state = boss.snapshot();
                        m = state.motion();
                    }
                    ready = null;
                    singleReady = false;
                }
            }
        }
        XenoSnapshot.Stage stage = state.stage(now);
        int age = (int) (now - m.start());
        Vec3d from = state.site().center();
        if (!m.sky() && !m.hand() && stage != WORLD_OPEN && stage != WITHDRAW && stage != WORLD_CLOSE && stage != CLOSED)
        {
            from = boss.eye((XenoMove.Eye) activeMove, state, age).pupil();
        }
        if (observing())
        {
            if (now >= m.closing())
            {
                sight.checkLock(from);
            } else
            {
                sight.observe(from, m.sky());
            }
        }
        LivingEntity target = m.target() >= 0 ? resolveTarget(m.target()) : sight.focus();
        if (m.sky() && target == null)
        {
            boss.lookAt(null);
        }
        if (now < m.closing() && target != null && sight.visible(from, target))
        {
            if (!m.hand())
            {
                boss.lookAt(target);
            }
            if (m.tracksFocus() || m.sky())
            {
                boss.focus(m.sky() ? target.getEyePos() : target.getPos());
            }
            if (tracking != null && age < m.timeline().begin() && !redirect(state, tracking.centered(target.getPos())) && activeMove.placement().recheckSupport())
            {
                withdraw(ABORT_TICKS);
                boss.publishFrame(activeMove, now);
                return;
            }
        }
        if (activeMove.placement().recheckSupport() && now < m.closing() && age <= m.timeline().impact())
        {
            XenoMotion live = boss.motion();
            if (!redirect(boss.snapshot(), new XenoOrder(activeMove, live.a(), live.b(), live.c(), live.radius(), live.ticks(), live.target())))
            {
                withdraw(ABORT_TICKS);
                boss.publishFrame(activeMove, now);
                return;
            }
        }
        if (stage == WINDUP || stage == ACTIVE || stage == RECOVER)
        {
            if (executor.tick(age) == XenoMove.Step.WITHDRAW)
            {
                withdraw(ABORT_TICKS);
                boss.publishFrame(activeMove, now);
                return;
            }
        }
        if (stage == SKY_WATCH && observing() && (age >= m.ticks() || loop != null) && age % SITE_RETRY_TICKS == 0)
        {
            ready = select(state, null, null);
            if (ready != null)
            {
                if (ready.site().space() == XenoSite.Space.SKY)
                {
                    begin(ready);
                    ready = null;
                } else
                {
                    withdraw(XenoSnapshot.CLOSE);
                }
            }
        } else if (now >= state.nextDoor())
        {
            next(state);
        }
        if (!boss.isRemoved())
        {
            boss.publishFrame(activeMove, now);
        }
    }

    private boolean redirect(XenoSnapshot state, XenoOrder aimed)
    {
        if (!placement.loaded(aimed))
        {
            return false;
        }
        XenoOrder order = placement.ground(aimed);
        if (order == null || !XenoPlacement.reachable(state.site(), order))
        {
            return false;
        }
        XenoMotion m = state.motion();
        if (m.a().squaredDistanceTo(order.a()) >= 1.e-8 || m.b().squaredDistanceTo(order.b()) >= 1.e-8 || m.c().squaredDistanceTo(order.c()) >= 1.e-8)
        {
            XenoSnapshot next = new XenoSnapshot(state.site(), m.redirect(order), state.castSeq());
            executor.redirect(next);
            boss.publish(next);
        }
        return true;
    }
}
