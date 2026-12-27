package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.util.math.Vec3d;

/**
 * Immutable portal frame. Only the sky projection ignores camera translation.
 */
public record XenoSite(Space space, Vec3d center, Vec3d normal)
{
    public static final int OPENING_HEIGHT = 54;

    public enum Space
    {
        SKY("sky", XenoSnapshot.SKY_RISE), EYE("eye", 18), HAND("hand", 62);

        public final String code;
        protected final int travel;

        private Space(String code, int travel)
        {
            this.code = code;
            this.travel = travel;
        }

        protected static Space parse(String code)
        {
            for (Space space : values())
            {
                if (space.code.equals(code))
                {
                    return space;
                }
            }
            return null;
        }
    }

    public Vec3d origin()
    {
        return space == Space.HAND ? center.subtract(XenoArm.MOUTH) : center;
    }

    public Vec3d right()
    {
        return new Vec3d(normal.z, 0, -normal.x).normalize();
    }
}
