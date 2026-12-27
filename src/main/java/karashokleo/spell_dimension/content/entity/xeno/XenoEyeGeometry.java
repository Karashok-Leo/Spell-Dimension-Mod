package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

/**
 * Eye ellipsoid and the actual front surface shared by beams and rendering.
 */
public record XenoEyeGeometry(Vec3d center, Vec3d pupil, double u, double v)
{
    protected static final double EYE_HEIGHT = 1.62;
    public static final double AIM_HEIGHT = .85;
    public static final Vec3d RADII = new Vec3d(11.6, 7.1, 5.8);
    public static final Vec3d SKY_RADII = new Vec3d(2.52, 1.94, 1.88);
    public static final float SKY_WIDTH = 4.55f;
    public static final float SKY_HEIGHT = 1.52f;
    public static final float HALF_WIDTH = 15.6f;
    public static final float HALF_HEIGHT = 5.6f;
    // Even the nearest point of the cornea stays on the far side of the lips.
    private static final double RECESS = 3.2;
    public static final double SKY_DISTANCE = 15;

    public static XenoEyeGeometry sample(XenoSnapshot snapshot, double age, Vec3d gaze)
    {
        XenoMotion m = snapshot.motion();
        XenoSite site = snapshot.site();
        // The world tear reveals a stationary globe. Only the pupil follows
        // the target, even during opening, interruption and closure.
        if (!m.sky())
        {
            return globe(site, RADII, RECESS, gaze);
        }

        double exitAge = m.closing() - m.start();
        double enter = ease((1 + Math.min(age, exitAge) / m.entry()) / .8);
        double leave = ease((age - exitAge) / (m.exit() * .8));
        // The directional view has no camera translation. Project movement
        // since acquisition at the same scale as the virtual sky camera.
        Vec3d offset = gaze.subtract(m.a());
        offset = offset.multiply(SKY_DISTANCE / Math.max(XenoSite.OPENING_HEIGHT, offset.length() * 2.5));
        gaze = site.center().add(site.normal().multiply(SKY_DISTANCE)).add(offset);
        return globe(site, SKY_RADII, .30 + 2.1 * (1 - enter * (1 - leave)), gaze);
    }

    protected static XenoEyeGeometry at(XenoSite site, Vec3d aim)
    {
        return globe(site, RADII, RECESS, aim.add(0, AIM_HEIGHT, 0));
    }

    private static XenoEyeGeometry globe(XenoSite site, Vec3d radii, double recess, Vec3d gaze)
    {
        Vec3d normal = site.normal(), right = site.right(), up = normal.crossProduct(right);
        Vec3d center = site.center().subtract(normal.multiply(radii.z + recess));

        // Intersect the centre-to-target ray with the ellipsoid. Transform
        // the direction as well as the point so stretching cannot skew aim.
        Vec3d direction = gaze.subtract(center);
        Vec3d pole = new Vec3d(direction.dotProduct(right) / radii.x, direction.dotProduct(up) / radii.y, Math.max(.01, direction.dotProduct(normal)) / radii.z).normalize();
        double u = pole.x * radii.x, v = pole.y * radii.y, z = pole.z * radii.z;
        Vec3d pupil = center.add(right.multiply(u)).add(up.multiply(v)).add(normal.multiply(z));
        return new XenoEyeGeometry(center, pupil, u, v);
    }
}
