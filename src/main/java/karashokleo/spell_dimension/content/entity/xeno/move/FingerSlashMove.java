package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

public final class FingerSlashMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(3, XenoMoves.HAND_TICKS, XenoMoves.HAND_WEIGHT, true, true, 9, null, 0);
    private static final Vec3d CUT_START = new Vec3d(-8.5, -24, 19);
    private static final Vec3d CUT_END = new Vec3d(7.5, -32, 19);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoPlacement.Profile placement()
    {
        return XenoPlacement.Profile.STRAIGHT;
    }

    @Override
    public XenoTimeline timeline(int ticks)
    {
        XenoTimeline t = XenoTimeline.standard(ticks);
        int launch = Math.round(ticks * .48f);
        int impact = launch + MathHelper.clamp(ticks / 12, 3, 7);
        return new XenoTimeline(t.begin(), t.end(), impact, launch, impact);
    }

    @Override
    public XenoOrder.Path path(Input input)
    {
        XenoOrder.Path curve = input.curve();
        if (curve == null)
        {
            double half = input.kind() == Kind.LOCKED ? 8 : Math.min(9, 6 + .6 * input.radius());
            return XenoOrder.Path.line(input.point(), new Vec3d(half, 0, 0));
        }
        Vec3d from = curve.a(), control = curve.b(), to = curve.c();
        Vec3d mid = from.lerp(to, .5).lerp(control, .5);
        Vec3d span = to.subtract(from);
        if (span.horizontalLengthSquared() < .001)
        {
            span = new Vec3d(12, 0, 0);
        }
        if (span.dotProduct(CUT_END.subtract(CUT_START)) < 0)
        {
            span = span.multiply(-1);
        }
        Vec3d half = span.normalize().multiply(Math.min(9, .5 * span.length()));
        return XenoOrder.Path.line(mid, half);
    }

    @Override
    public Vec3d aim(XenoMotion m, Vec3d focus, double age)
    {
        return m.path(.5);
    }

    private static double drawFraction(XenoMotion m, double age)
    {
        double x = MathHelper.clamp((age - m.timeline().begin()) / (m.timeline().firstActive() - m.timeline().begin()), 0, 1);
        return x * x * (2.18 - 1.18 * x);
    }

    private static Vec3d slashPoint(XenoMotion m, double age)
    {
        return CUT_START.lerp(CUT_END, drawFraction(m, age));
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
        XenoMotion m = frame.motion();
        double age = frame.age();
        int ticks = m.ticks();
        double active = frame.active();
        Vec3d opening = frame.opening();
        Vec3d rest = frame.rest();
        double draw = drawFraction(m, age);
        double follow = MathHelper.clamp((age - m.timeline().firstActive()) / (ticks * .11), 0, 1);
        double relax = ease((age - m.timeline().firstActive() - ticks * .09) / (ticks - m.timeline().firstActive() - ticks * .09));
        double root = ease(age / (.82 * m.timeline().begin()));
        g.point = root * (1 - ease((age - m.timeline().firstActive() - ticks * .08) / (ticks * .24)));
        g.fist = root * (.96 - .54 * relax);
        Vec3d direction = new Vec3d(.55 * draw - .15 + .12 * follow, -.86, .76).normalize();
        g.lead = .79 * active;
        g.drive = new Vec3d(.08 + .44 * drawFraction(m, age - 2), -.77 + .36 * relax, .74).normalize();
        Vec3d arc = CUT_END.subtract(CUT_START).multiply(.19 * (1 - Math.pow(1 - follow, 2)));
        Vec3d tip = opening.add(slashPoint(m, age)).add(arc);
        g.weight = active * (1 - relax);
        g.anchor = rest.lerp(tip, g.weight);
        g.local = new Vec3d(-3.8, 17.55, 0).multiply(g.weight);
        g.wrist = arm -> arm.point(direction, .14).lerp(new XenoArm.Angles(-.31, .25, .04), relax);
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.hand(frame);
        XenoMotion m = frame.state().motion();
        double age = frame.age();
        if (frame.casting())
        {
            Vec3d origin = frame.state().site().origin();
            output.strikeAge = (float) (age - m.timeline().impact());
            output.drawn = (float) drawFraction(m, age);
            output.launchAge = (float) (age - m.timeline().firstActive());
            output.flight = MathHelper.clamp(output.launchAge / (m.timeline().impact() - m.timeline().firstActive()), 0, 1);
            output.source = origin.add(slashPoint(m, age));
            output.cutA = origin.add(CUT_START);
            output.cutC = origin.add(CUT_END);
        }
    }

    @Override
    public Execution createExecution()
    {
        return new Cast();
    }

    private static final class Cast implements Execution
    {
        @Override
        public Step tick(MoveContext context, int time)
        {
            XenoMotion m = context.snapshot().motion();
            if (time == m.timeline().firstActive())
            {
                context.sound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 8, .54f);
            }
            if (time == m.timeline().impact())
            {
                // One straight damage corridor, followed by terrain-only bursts.
                Vec3d side = m.tangent(.5);
                context.contact(m.a(), m.c(), m.radius(), 36, new Vec3d(-side.z, 1.8, side.x), null);
                double length = m.a().distanceTo(m.c());
                context.sound(SoundEvents.ENTITY_GENERIC_EXPLODE, 8, .48f);
                for (int i = 0; i <= 20; i++)
                {
                    Vec3d p = m.a().lerp(m.c(), i / 20.);
                    context.particles(ParticleTypes.DRAGON_BREATH, p.add(0, .6, 0), 2, .22, .52, .22, .14);
                }
                int blasts = MathHelper.clamp((int) Math.ceil(length / 5), 1, 12);
                for (int i = 0; i < blasts; i++)
                {
                    context.burst(m.path((i + .5) / blasts), MathHelper.clamp(.68f * m.radius(), 2, 4));
                }
            }
            return Step.CONTINUE;
        }
    }
}
