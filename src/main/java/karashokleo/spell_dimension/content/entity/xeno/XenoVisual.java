package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

public final class XenoVisual
{
    public record Frame(XenoSnapshot state, double age, boolean casting, Vec3d aim, @Nullable XenoMotion.Pose pose, @Nullable XenoEyeGeometry globe, boolean held)
    {
    }

    public record Ghost(double lag, double density)
    {
    }

    private static final double GHOST_LAG = 1.08;
    private static final List<Ghost> GHOSTS = List.of(new Ghost(2 * GHOST_LAG, .146), new Ghost(GHOST_LAG, .228));
    public float lid;
    public float flight = -1;
    public float crush = -1;
    public float strikeAge = -10000;
    public float warning;
    public float heat;
    public float beam;
    public float radius;
    public float drawn;
    public float launchAge;
    public float furrows;
    public int waveTicks;
    public boolean floor;
    public int trailMask;
    public Vec3d source;
    public Vec3d aim;
    public Vec3d palm = Vec3d.ZERO;
    public Vec3d cutA;
    public Vec3d cutC;
    public List<Ghost> ghosts = List.of();

    public XenoVisual()
    {
    }

    public XenoVisual(Frame frame)
    {
        lid = frame.globe() == null ? 0 : 1;
        aim = frame.aim();
        source = cutA = cutC = frame.state().site().origin();
        radius = frame.state().motion().radius();
    }

    public void hand(Frame frame)
    {
        floor = true;
        if (frame.casting())
        {
            ghosts = GHOSTS;
            int first = frame.state().motion().timeline().firstActive();
            heat = (float) (ease(frame.age() / first) * ease((first + 6 - frame.age()) / 6));
        }
    }

    public void ground(Frame frame, double reach)
    {
        radius = (float) reach;
        if (frame.casting())
        {
            int impact = frame.state().motion().timeline().impact();
            strikeAge = (float) (frame.age() - impact);
            warning = strikeAge < 0 ? (float) frame.age() / impact : 0;
        }
    }

    public void beam(Frame frame, Vec3d emitter)
    {
        XenoTimeline t = frame.state().motion().timeline();
        double age = frame.age();
        beam = (float) (ease((age - t.begin() + 1) / 3) * ease((t.end() + 2 - age) / 3));
        heat = (float) (ease(age / t.begin()) * ease((t.end() + 9 - age) / 9));
        source = emitter;
    }
}
