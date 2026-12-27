package karashokleo.spell_dimension.client.render.xeno;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import karashokleo.spell_dimension.content.entity.xeno.XenoArm;
import karashokleo.spell_dimension.content.entity.xeno.XenoMotion;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3d;

import java.util.Arrays;
import java.util.List;

/**
 * Fixed connectivity, varying control points. Two Catmull-Clark steps turn the
 * posed cage into a single skin, including the five branch points. The stencils
 * and scratch vectors are reused on the render thread for each pose.
 */
public final class XenoSkin
{
    protected static final float MATERIAL_DEPTH = 16;
    private final Step first;
    private final Step second;
    private final Vector3d[] positions;
    private final Vector3d[] normals;
    private final Vector3d[] material;

    protected XenoSkin(List<Vec3d> rest, List<int[]> faces)
    {
        int count = rest.size();
        first = new Step(count, faces.toArray(int[][]::new));
        second = new Step(first.result.length, first.quads);
        positions = vectors(count);
        normals = vectors(second.result.length);
        Vector3d[] bind = subdivide(rest);
        material = new Vector3d[bind.length];
        Arrays.setAll(material, i -> new Vector3d(bind[i]));
    }

    private static Vector3d[] vectors(int n)
    {
        Vector3d[] v = new Vector3d[n];
        Arrays.setAll(v, i -> new Vector3d());
        return v;
    }

    private Vector3d[] subdivide(List<Vec3d> cage)
    {
        for (int i = 0; i < positions.length; i++)
        {
            Vec3d p = cage.get(i);
            positions[i].set(p.x, p.y, p.z);
        }
        return second.apply(first.apply(positions));
    }

    // Compress the subdivided sleeve at the throat before rebuilding normals.
    private static void fitMouth(Vector3d p)
    {
        Vec3d m = XenoArm.MOUTH, n = XenoMotion.SKY_RAY;
        double x = p.x - m.x, y = p.y - m.y, z = p.z - m.z;
        double d = Math.abs(n.x * x + n.y * y + n.z * z);
        if (d >= 13)
        {
            return;
        }
        Vec3d r = XenoArm.GATE_RIGHT, u = XenoArm.GATE_UP;
        double a = r.x * x + r.z * z, b = u.x * x + u.y * y + u.z * z;
        double radius = Math.hypot(a / XenoArm.CLEAR_X, b / XenoArm.CLEAR_Y);
        if (radius <= .72)
        {
            return;
        }
        double cap = .72 + .17 * Math.tanh((radius - .72) / .17);
        double k = (cap / radius - 1) * (1 - XenoMotion.ease((d - 3) / 10));
        p.add(k * (r.x * a + u.x * b), k * u.y * b, k * (r.z * a + u.z * b));
    }

    protected void draw(BufferBuilder b, List<Vec3d> cage, Vec3d origin, XenoHandMesh.Floor floor)
    {
        Vector3d[] surface = subdivide(cage);
        for (int i = 0; i < surface.length; i++)
        {
            Vector3d v = surface[i];
            if (floor != null)
            {
                floor.fit(v);
            }
            v.sub(origin.x, origin.y, origin.z);
            fitMouth(v);
            normals[i].zero();
        }
        // Area-weight the face normals after terrain fitting. A vertex in the
        // web between fingers receives contributions from both digits and palm.
        Vector3d u = new Vector3d(), v = new Vector3d();
        for (int[] q : second.quads)
        {
            surface[q[2]].sub(surface[q[0]], u);
            surface[q[3]].sub(surface[q[1]], v);
            u.cross(v);
            for (int j : q)
            {
                normals[j].add(u);
            }
        }
        for (Vector3d n : normals)
        {
            if (n.lengthSquared() > 1.e-14)
            {
                n.normalize();
            }
        }
        for (int[] q : second.quads)
        {
            for (int j : q)
            {
                // Z stays within eight blocks of the flattened bind pose.
                // Store it in the unused byte next to the packed unit normal.
                Vector3d p = surface[j], n = normals[j], bind = material[j];
                b.vertex(p.x, p.y, p.z).texture((float) bind.x, (float) -bind.y).color((float) (.5 + .5 * n.x), (float) (.5 + .5 * n.y), (float) (.5 + .5 * n.z), (float) (.5 + bind.z / MATERIAL_DEPTH)).next();
            }
        }
    }

    private static final class Step
    {
        private final int[][] faces;
        private final int[][] quads;
        private final int[] valence;
        private final Vector3d[] result;

        private Step(int count, int[][] faces)
        {
            this.faces = faces;
            quads = new int[4 * faces.length][4];
            valence = new int[count];
            Long2IntOpenHashMap edges = new Long2IntOpenHashMap();
            for (int i = 0; i < faces.length; i++)
            {
                int[] f = faces[i];
                for (int j = 0; j < 4; j++)
                {
                    int a = f[j], b = f[(j + 1) % 4];
                    valence[a]++;
                    long key = ((long) Math.min(a, b) << 32) | Math.max(a, b);
                    int edge = edges.computeIfAbsent(key, k -> count + faces.length + edges.size());
                    int[] q = quads[4 * i + j];
                    q[0] = a;
                    q[1] = edge;
                    q[2] = count + i;
                    quads[4 * i + (j + 1) % 4][3] = edge;
                }
            }
            result = vectors(count + faces.length + edges.size());
        }

        private Vector3d[] apply(Vector3d[] src)
        {
            for (Vector3d p : result)
            {
                p.zero();
            }
            for (int i = 0; i < faces.length; i++)
            {
                Vector3d center = result[src.length + i];
                for (int j : faces[i])
                {
                    center.add(src[j]);
                }
                center.mul(.25);
            }
            // Each oriented half-edge contributes its start and face centre.
            // Opposite sides share the same new edge vertex.
            for (int i = 0; i < quads.length; i++)
            {
                int[] q = quads[i];
                int a = q[0];
                Vector3d center = result[q[2]];
                result[q[1]].fma(.25, src[a]).fma(.25, center);
                int next = faces[i / 4][(i + 1) % 4];
                result[a].add(center).add(src[next]);
            }
            for (int i = 0; i < src.length; i++)
            {
                double n = valence[i];
                if (n != 0)
                {
                    result[i].mul(1 / (n * n)).fma((n - 2) / n, src[i]);
                }
            }
            return result;
        }
    }
}
