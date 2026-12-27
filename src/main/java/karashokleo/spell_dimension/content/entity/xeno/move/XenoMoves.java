package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.XenoSite;

import java.util.*;

public final class XenoMoves
{
    public record Slot(XenoMove move, float cap)
    {
    }

    protected static final int EYE_TICKS = 50;
    protected static final int HAND_TICKS = 76;
    protected static final int EYE_WEIGHT = 14;
    protected static final int HAND_WEIGHT = 7;
    public static final float PATH_CAP = 3;

    private static final List<XenoMove> AUTOMATIC = new ArrayList<>();
    private static final Map<Integer, Slot> SEQUENCE = new TreeMap<>();
    private static final Set<XenoMove> CLEARING = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<XenoMove> SUPPORTED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static XenoMove fallback;

    public static final XenoMove EYE_ROAM = add(new EyeRoamMove(), Role.WATCH, XenoPlay.MAX_RADIUS, 0);
    public static final XenoMove EYE_STARE = add(new EyeStareMove(), Role.NORMAL, XenoPlay.MAX_RADIUS, 2, 8);
    public static final XenoMove EYE_BEAM = add(new EyeBeamMove(), Role.NORMAL, PATH_CAP, 4, 10);
    public static final XenoMove EYE_BLINK_BURST = add(new EyeBlinkBurstMove(), Role.NORMAL, XenoPlay.MAX_RADIUS, 6, 12);
    public static final XenoMove HOVER = add(new HoverMove(), Role.NORMAL, XenoPlay.MAX_RADIUS);
    public static final XenoMove SLAM = add(new SlamMove(), Role.SUPPORTED, XenoPlay.MAX_RADIUS, 3);
    public static final XenoMove SWEEP = add(new SweepMove(), Role.NORMAL, PATH_CAP, 5);
    public static final XenoMove PALM_SLAP = add(new PalmSlapMove(), Role.SUPPORTED, XenoPlay.MAX_RADIUS, 7);
    public static final XenoMove GRAB = add(new GrabMove(), Role.NORMAL, XenoPlay.MAX_RADIUS, 1);
    public static final XenoMove FINGER_SLASH = add(new FingerSlashMove(), Role.NORMAL, PATH_CAP, 9);
    public static final XenoMove PALM_LASER = add(new PalmLaserMove(), Role.FALLBACK, PATH_CAP, 13);
    public static final XenoMove CLAW_DRAG = add(new ClawDragMove(), Role.CLEARING, PATH_CAP, 11);

    private static final List<XenoMove> AUTOMATIC_LIST = List.copyOf(AUTOMATIC);
    private static final List<Slot> ROTATION_LIST = List.copyOf(SEQUENCE.values());

    private enum Role
    {
        NORMAL, WATCH, CLEARING, SUPPORTED, FALLBACK
    }

    private static XenoMove add(XenoMove move, Role role, float cap, Integer... slots)
    {
        boolean hand = move instanceof XenoMove.Hand;
        boolean eye = move instanceof XenoMove.Eye;
        XenoMove.Rules rules = move.rules();
        if (hand == eye || hand != (move.placement().space() == XenoSite.Space.HAND) || move.organ() != (hand ? XenoMove.Organ.HAND : XenoMove.Organ.EYE))
        {
            throw new IllegalArgumentException("Invalid organ or portal for " + move.getClass().getSimpleName());
        }
        if (!XenoPlay.valid(rules.radius(), rules.ticks()) || rules.weight() < 0 || rules.cooldownTicks() < 0)
        {
            throw new IllegalArgumentException("Invalid xeno rules for " + move.getClass().getSimpleName());
        }
        for (int ticks = XenoPlay.MIN_TICKS; ticks <= XenoPlay.MAX_TICKS; ticks++)
        {
            if (!move.timeline(ticks).valid(ticks))
            {
                throw new IllegalArgumentException("Invalid timeline for " + move.getClass().getSimpleName() + " at " + ticks);
            }
        }
        if (rules.weight() > 0)
        {
            AUTOMATIC.add(move);
        }
        switch (role)
        {
            case WATCH ->
            {
                if (move.placement().space() != XenoSite.Space.SKY)
                {
                    throw new IllegalStateException("Expected sky space for watch move");
                }
            }
            case CLEARING -> CLEARING.add(move);
            case SUPPORTED -> SUPPORTED.add(move);
            case FALLBACK -> fallback = move;
            case NORMAL ->
            {
            }
        }
        for (int index : slots)
        {
            if (SEQUENCE.put(index, new Slot(move, cap)) != null)
            {
                throw new IllegalStateException("Duplicate xeno rotation slot " + index);
            }
        }
        return move;
    }

    public static XenoMove watch()
    {
        return EYE_ROAM;
    }

    public static List<XenoMove> automatic()
    {
        return AUTOMATIC_LIST;
    }

    public static List<Slot> rotation()
    {
        return ROTATION_LIST;
    }

    public static boolean isClearing(XenoMove move)
    {
        return CLEARING.contains(move);
    }

    public static XenoMove fallback(XenoMove move)
    {
        return SUPPORTED.contains(move) ? fallback : null;
    }
}
