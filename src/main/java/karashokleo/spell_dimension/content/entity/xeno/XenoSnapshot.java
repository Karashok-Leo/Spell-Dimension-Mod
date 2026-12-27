package karashokleo.spell_dimension.content.entity.xeno;

import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import static karashokleo.spell_dimension.content.entity.xeno.XenoSnapshot.Stage.*;

/**
 * Portal frame and generic motion replicated in one tracker update.
 */
public record XenoSnapshot(XenoSite site, XenoMotion motion, long castSeq)
{
    private static final int SCHEMA = 1;
    private static final long INDEFINITE = Long.MAX_VALUE - XenoSnapshot.CLOSE - XenoSnapshot.GAP;
    public static final int SKY_RISE = 20;
    public static final int WORLD_RISE = 12;
    public static final int CLOSE = 12;
    public static final int GAP = 4;

    public enum Stage
    {
        SKY_OPEN, SKY_WATCH, SKY_CLOSE, CLOSED,
        WORLD_OPEN, EMERGE, WINDUP, ACTIVE, RECOVER, WITHDRAW, WORLD_CLOSE
    }

    public Stage stage(double now)
    {
        if (now >= motion.closeAt() + CLOSE)
        {
            return CLOSED;
        }
        if (motion.sky())
        {
            return now >= motion.closing() ? SKY_CLOSE : now < motion.start() ? SKY_OPEN : SKY_WATCH;
        }
        if (now >= motion.closeAt())
        {
            return WORLD_CLOSE;
        }
        if (now >= motion.closing())
        {
            return WITHDRAW;
        }
        double age = now - motion.start();
        if (age < -motion.entry())
        {
            return WORLD_OPEN;
        }
        if (age < 0)
        {
            return EMERGE;
        }
        if (age < motion.timeline().firstActive())
        {
            return WINDUP;
        }
        return age < motion.timeline().lastActive() + 1 ? ACTIVE : RECOVER;
    }

    protected long nextDoor()
    {
        return motion.closeAt() + CLOSE + GAP;
    }

    protected static XenoSnapshot create(XenoPlacement.Plan plan, long now, boolean observing, @Nullable XenoSnapshot previous, boolean sameCast)
    {
        XenoSite site = plan.site();
        XenoOrder order = plan.order();
        XenoMove move = order.move();
        int ticks = order.ticks();
        boolean sky = site.space() == XenoSite.Space.SKY;
        boolean continuing = sky && previous != null && previous.motion.sky() && previous.motion.closing() > now && site.equals(previous.site);
        int travel = site.space().travel;
        long openedAt = continuing || plan.join() ? previous.motion.openedAt() : now;
        long start = continuing ? previous.motion.start() : plan.join() ? now : now + travel + (sky ? 0 : WORLD_RISE);
        long closing = sky && observing ? INDEFINITE : Math.max(start, now) + ticks;
        XenoMotion motion = new XenoMotion(
            sky,
            move.organ() == XenoMove.Organ.HAND,
            move.tracksFocus(order),
            openedAt,
            start,
            ticks,
            order.radius(),
            order.a(),
            order.b(),
            order.c(),
            order.target(),
            travel,
            closing,
            sky ? CLOSE : travel,
            move.timeline(ticks)
        );
        long seq = previous == null ? 1 : previous.castSeq + (continuing && sameCast ? 0 : 1);
        return new XenoSnapshot(site, motion, seq);
    }

    protected NbtCompound pack()
    {
        NbtCompound n = new NbtCompound();
        n.putInt("schema", SCHEMA);
        n.putLong("castSeq", castSeq);
        n.putLong("openedAt", motion.openedAt());
        n.putString("space", site.space().code);
        n.putBoolean("hand", motion.hand());
        n.putBoolean("tracksFocus", motion.tracksFocus());
        put(n, "center", site.center());
        put(n, "normal", site.normal());
        n.putLong("start", motion.start());
        n.putInt("ticks", motion.ticks());
        n.putFloat("radius", motion.radius());
        n.putInt("target", motion.target());
        n.putInt("entry", motion.entry());
        n.putLong("closing", motion.closing());
        n.putInt("exit", motion.exit());
        n.putInt("tlBegin", motion.timeline().begin());
        n.putInt("tlEnd", motion.timeline().end());
        n.putInt("tlImpact", motion.timeline().impact());
        n.putInt("tlFirst", motion.timeline().firstActive());
        n.putInt("tlLast", motion.timeline().lastActive());
        put(n, "a", motion.a());
        put(n, "b", motion.b());
        put(n, "c", motion.c());
        return n;
    }

    @Nullable
    protected static XenoSnapshot unpack(NbtCompound n)
    {
        if (n.isEmpty())
        {
            return null;
        }
        require(n, NbtElement.INT_TYPE, "schema", "ticks", "target", "entry", "exit", "tlBegin", "tlEnd", "tlImpact", "tlFirst", "tlLast");
        require(n, NbtElement.LONG_TYPE, "castSeq", "openedAt", "start", "closing");
        require(n, NbtElement.STRING_TYPE, "space");
        require(n, NbtElement.FLOAT_TYPE, "radius");
        XenoSite.Space space = XenoSite.Space.parse(n.getString("space"));
        if (n.getInt("schema") != SCHEMA || space == null)
        {
            throw new IllegalArgumentException("Unknown xeno schema or space");
        }
        boolean sky = space == XenoSite.Space.SKY;
        boolean hand = n.getBoolean("hand");
        boolean tracksFocus = n.getBoolean("tracksFocus");
        if (hand != (space == XenoSite.Space.HAND))
        {
            throw new IllegalArgumentException("Mismatched xeno space and hand flag");
        }
        Vec3d normal = get(n, "normal");
        if (normal.horizontalLengthSquared() < 1.e-8 || Math.abs(normal.lengthSquared() - 1) > 1.e-5)
        {
            throw new IllegalArgumentException("Invalid xeno normal");
        }
        XenoSite site = new XenoSite(space, get(n, "center"), normal);
        long seq = n.getLong("castSeq");
        long openedAt = n.getLong("openedAt");
        long start = n.getLong("start");
        long closing = n.getLong("closing");
        int ticks = n.getInt("ticks");
        int target = n.getInt("target");
        int exit = n.getInt("exit");
        float radius = n.getFloat("radius");
        if (seq <= 0 || target < -1 || !XenoPlay.valid(radius, ticks) || n.getInt("entry") != space.travel || exit <= 0 || exit > XenoPlay.MAX_TICKS || sky && exit != CLOSE)
        {
            throw new IllegalArgumentException("Invalid xeno parameters");
        }
        if (openedAt < 0 || start < openedAt || start > INDEFINITE - 2L * XenoPlay.MAX_TICKS || closing < openedAt || closing > INDEFINITE - (sky ? 0 : exit))
        {
            throw new IllegalArgumentException("Invalid xeno clock");
        }
        long delay = start - openedAt;
        if (sky ? delay != SKY_RISE : delay < WORLD_RISE + space.travel || closing > start + ticks)
        {
            throw new IllegalArgumentException("Invalid xeno duration");
        }
        XenoTimeline timeline = new XenoTimeline(n.getInt("tlBegin"), n.getInt("tlEnd"), n.getInt("tlImpact"), n.getInt("tlFirst"), n.getInt("tlLast"));
        if (!timeline.valid(ticks))
        {
            throw new IllegalArgumentException("Invalid xeno timeline");
        }
        XenoMotion motion = new XenoMotion(sky, hand, tracksFocus, openedAt, start, ticks, radius, get(n, "a"), get(n, "b"), get(n, "c"), target, space.travel, closing, exit, timeline);
        return new XenoSnapshot(site, motion, seq);
    }

    private static void require(NbtCompound n, int type, String... keys)
    {
        for (String key : keys)
        {
            if (!n.contains(key, type))
            {
                throw new IllegalArgumentException("Invalid xeno field " + key);
            }
        }
    }

    private static void put(NbtCompound n, String key, Vec3d v)
    {
        n.putDouble(key + "x", v.x);
        n.putDouble(key + "y", v.y);
        n.putDouble(key + "z", v.z);
    }

    private static Vec3d get(NbtCompound n, String key)
    {
        require(n, NbtElement.DOUBLE_TYPE, key + "x", key + "y", key + "z");
        Vec3d value = new Vec3d(n.getDouble(key + "x"), n.getDouble(key + "y"), n.getDouble(key + "z"));
        if (!Double.isFinite(value.lengthSquared()))
        {
            throw new IllegalArgumentException("Invalid xeno vector " + key);
        }
        return value;
    }
}
