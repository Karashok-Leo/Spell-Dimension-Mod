package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoMoves;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class XenoMoveSelector
{
    private static final int MISSES_BEFORE_CLEARING = 2;
    private final Map<Object, Long> nextAllowed = new HashMap<>();
    private XenoMove last;
    private int misses;

    protected static final class Rotation
    {
        private static final int RANGE = 100;
        protected final Vec3d center;
        protected final float radius;
        protected final int ticks;
        private int index;

        protected Rotation(Vec3d origin, Vec3d center, float radius, int ticks)
        {
            if (!XenoPlay.valid(radius, ticks) || !(origin.squaredDistanceTo(center) <= RANGE * RANGE))
            {
                throw new IllegalArgumentException("Invalid xeno demonstration");
            }
            this.center = center;
            this.radius = radius;
            this.ticks = ticks;
        }

        @Nullable
        protected XenoMoves.Slot next(boolean watching)
        {
            List<XenoMoves.Slot> slots = XenoMoves.rotation();
            for (int i = 0; i < slots.size(); i++)
            {
                XenoMoves.Slot slot = slots.get(index);
                index = (index + 1) % slots.size();
                if (!watching || slot.move() != XenoMoves.watch())
                {
                    return slot;
                }
            }
            return null;
        }
    }

    private record Choice(XenoMove move, int weight)
    {
    }

    protected interface Prepare
    {
        XenoPlacement.Result place(XenoMove move, XenoMove.Input input, @Nullable Vec3d clearingPoint);
    }

    protected boolean allowed(XenoMove move, long now)
    {
        Object group = move.rules().group();
        return nextAllowed.getOrDefault(group == null ? move : group, 0L) <= now;
    }

    protected void opened(XenoPlacement.Plan plan, long now)
    {
        XenoMove move = plan.order().move();
        if (plan.site().space() != XenoSite.Space.SKY)
        {
            last = move;
        }
        if (plan.clearingPoint() != null)
        {
            misses = 0;
        }
        XenoMove.Rules rules = move.rules();
        if (rules.cooldownTicks() > 0)
        {
            Object group = rules.group();
            nextAllowed.put(group == null ? move : group, now + rules.cooldownTicks());
        }
    }

    protected void record(boolean connected)
    {
        misses = connected ? 0 : misses + 1;
    }

    protected void resetMisses()
    {
        misses = 0;
    }

    protected static XenoMove.Input locked(XenoEyeSight sight, float radius, int ticks)
    {
        return new XenoMove.Input(XenoMove.Kind.LOCKED, sight.lastSeen(), null, sight.heading(), radius, ticks, sight.target());
    }

    @Nullable
    protected XenoPlacement.Plan choose(ServerWorld world, XenoEyeSight sight, Vec3d origin, Prepare prepare)
    {
        List<XenoMove> pool = XenoMoves.automatic();
        boolean clearing = misses >= MISSES_BEFORE_CLEARING && pool.stream().anyMatch(XenoMoves::isClearing);
        XenoMove.Selection selection = new XenoMove.Selection(origin.distanceTo(sight.lastSeen()), sight.focus() != null, sight.lastSeen(), last, last == null ? null : last.organ(), misses, world.getTime(), clearing);
        List<Choice> choices = new ArrayList<>();
        for (XenoMove move : pool)
        {
            if (clearing && !XenoMoves.isClearing(move) || !allowed(move, selection.now()) || !move.canSelect(selection))
            {
                continue;
            }
            int weight = move.rules().weight();
            if (move == last)
            {
                weight = 1;
            } else if (last != null && move.organ() == last.organ())
            {
                weight = Math.max(1, weight / 2);
            }
            choices.add(new Choice(move, weight));
        }
        Vec3d point = clearing ? sight.lastSeen() : null;
        while (!choices.isEmpty())
        {
            double roll = world.random.nextDouble() * choices.stream().mapToLong(Choice::weight).sum();
            int index = 0;
            while ((roll -= choices.get(index).weight()) >= 0)
            {
                index++;
            }
            XenoMove move = choices.remove(index).move();
            XenoMove.Rules rules = move.rules();
            XenoPlacement.Result result = prepare.place(move, locked(sight, rules.radius(), rules.ticks()), point);
            if (result.failure() == XenoPlacement.Failure.NO_SUPPORT)
            {
                XenoMove fallback = XenoMoves.fallback(move);
                if (fallback != null && choices.removeIf(choice -> choice.move() == fallback))
                {
                    XenoOrder.Path path = new XenoOrder.Path(sight.lastSeen());
                    XenoMove.Input input = new XenoMove.Input(XenoMove.Kind.CURVE, sight.lastSeen(), path, sight.heading(), Math.min(XenoMoves.PATH_CAP, rules.radius()), rules.ticks(), sight.target());
                    result = prepare.place(fallback, input, point);
                }
            }
            if (result.plan() != null)
            {
                return result.plan();
            }
        }
        return null;
    }
}
