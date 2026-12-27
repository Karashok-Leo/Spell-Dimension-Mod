package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

public interface XenoMove
{
    enum Organ
    {
        EYE, HAND
    }

    enum Step
    {
        CONTINUE, WITHDRAW
    }

    enum StopReason
    {
        FINISHED, INTERRUPTED, RETIRED, UNLOADED
    }

    enum Kind
    {
        AT, CURVE, FOLLOW, LOCKED
    }

    record Rules(float radius, int ticks, int weight, boolean countsMiss, boolean debugVisible, int sortKey, @Nullable Identifier group, int cooldownTicks)
    {
    }

    record Selection(double distance, boolean visible, @Nullable Vec3d lastSeen, @Nullable XenoMove last, @Nullable Organ lastOrgan, int misses, long now, boolean clearing)
    {
    }

    record Input(Kind kind, Vec3d point, @Nullable XenoOrder.Path curve, Vec3d heading, float radius, int ticks, int target)
    {
    }

    Organ organ();

    Rules rules();

    default boolean canSelect(Selection selection)
    {
        return true;
    }

    default XenoOrder.Path path(Input input)
    {
        return input.curve() == null ? new XenoOrder.Path(input.point()) : input.curve();
    }

    XenoPlacement.Profile placement();

    default XenoTimeline timeline(int ticks)
    {
        return XenoTimeline.standard(ticks);
    }

    default double progress(double linear)
    {
        return linear;
    }

    default double progress(XenoMotion m, double age)
    {
        return progress(m.linearProgress(age));
    }

    default boolean tracksFocus(XenoOrder order)
    {
        return false;
    }

    default Vec3d aim(XenoMotion motion, Vec3d focus, double age)
    {
        return motion.a();
    }

    Execution createExecution();

    void sampleVisual(XenoVisual.Frame frame, XenoVisual output);

    interface Execution
    {
        Step tick(MoveContext context, int age);

        default void stop(MoveContext context, StopReason reason)
        {
        }

        default void charge(MoveContext context)
        {
            context.sound(SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 5, .58f);
        }
    }

    final class Idle implements Execution
    {
        @Override
        public Step tick(MoveContext context, int age)
        {
            return Step.CONTINUE;
        }

        @Override
        public void charge(MoveContext context)
        {
        }
    }

    interface Hand extends XenoMove
    {
        @Override
        default Organ organ()
        {
            return Organ.HAND;
        }

        @Override
        default XenoPlacement.Profile placement()
        {
            return XenoPlacement.Profile.HAND;
        }

        default int tail(XenoMotion motion)
        {
            return 0;
        }

        void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture output);

        default XenoDigits.Contact contact(XenoMotion motion, double age, int digit)
        {
            return XenoDigits.Contact.NONE;
        }

        default XenoDigits.ContactData[] sampleContacts(XenoMotion motion, XenoMotion.Pose pose, double age)
        {
            XenoDigits.ContactData[] out = new XenoDigits.ContactData[XenoDigits.COUNT];
            for (int i = 0; i < XenoDigits.COUNT; i++)
            {
                XenoDigits.Contact c = contact(motion, age, i);
                out[i] = new XenoDigits.ContactData(c.level(), c.lift(), c.fan(), c.curl(), c.weight().applyAsDouble(pose), c.bend());
            }
            return out;
        }

        @Override
        default void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
        {
            output.hand(frame);
        }
    }

    interface Eye extends XenoMove
    {
        @Override
        default Organ organ()
        {
            return Organ.EYE;
        }

        @Override
        default XenoPlacement.Profile placement()
        {
            return XenoPlacement.Profile.EYE;
        }

        default Vec3d gaze(XenoSnapshot state, Vec3d aim, double age)
        {
            return aim.add(0, XenoEyeGeometry.AIM_HEIGHT, 0);
        }
    }
}
