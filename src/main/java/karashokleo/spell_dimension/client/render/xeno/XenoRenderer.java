package karashokleo.spell_dimension.client.render.xeno;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import karashokleo.spell_dimension.SpellDimension;
import karashokleo.spell_dimension.content.entity.xeno.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class XenoRenderer
{
    private static final List<XenoEntity> ACTIVE = new ArrayList<>();

    private static ShaderProgram shadow;
    private static ShaderProgram sky;
    private static ShaderProgram xeno;
    private static SimpleFramebuffer scene;
    private static SimpleFramebuffer body;
    private static SimpleFramebuffer farSide;
    private static VertexBuffer limb;
    private static boolean terrainDepthCaptured;

    private static NativeImageBackedTexture surface;
    private static XenoEntity surfaceOwner;
    private static long surfaceTick;

    // Refresh a band of the terrain height map each tick as chunks load.
    private static final int SIZE = 336;
    private static final int BANDS = 16;
    private static final int ROWS = SIZE / BANDS;
    private static final int HEIGHT_BIAS = 1 << 15;

    private static void updateSurface(XenoEntity boss)
    {
        World world = boss.getWorld();
        long tick = world.getTime();
        if (surfaceOwner == boss && tick == surfaceTick)
        {
            return;
        }
        if (surface == null)
        {
            surface = new NativeImageBackedTexture(SIZE, SIZE, false);
        }

        NativeImage image = surface.getImage();
        BlockPos base = boss.getBlockPos();
        boolean refreshAll = surfaceOwner != boss;
        int first = refreshAll ? 0 : (int) (tick % BANDS) * ROWS;
        int last = refreshAll ? SIZE : first + ROWS;
        for (int z = first; z < last; z++)
        {
            for (int x = 0; x < SIZE; x++)
            {
                int wx = base.getX() + x - SIZE / 2;
                int wz = base.getZ() + z - SIZE / 2;
                int code = 0;
                if (world.isChunkLoaded(wx >> 4, wz >> 4))
                {
                    int height = world.getTopY(Heightmap.Type.MOTION_BLOCKING, wx, wz);
                    if (height > world.getBottomY())
                    {
                        code = MathHelper.clamp(height - base.getY() + HEIGHT_BIAS, 1, 65535);
                    }
                }
                image.setColor(x, z, 0xff000000 | code);
            }
        }
        surface.upload();
        surfaceTick = tick;
        surfaceOwner = boss;
    }

    public static void register()
    {
        CoreShaderRegistrationCallback.EVENT.register(
            ctx ->
            {
                ctx.register(SpellDimension.modLoc("xeno_shadow"), VertexFormats.POSITION_TEXTURE_COLOR, shader -> shadow = shader);
                ctx.register(SpellDimension.modLoc("xeno_sky"), VertexFormats.POSITION, shader -> sky = shader);
                ctx.register(SpellDimension.modLoc("xeno"), VertexFormats.POSITION, shader -> xeno = shader);
            }
        );
        ClientEntityEvents.ENTITY_LOAD.register(
            (entity, world) ->
            {
                if (entity instanceof XenoEntity boss)
                {
                    ACTIVE.add(boss);
                }
            }
        );
        ClientEntityEvents.ENTITY_UNLOAD.register(
            (entity, world) ->
            {
                if (entity instanceof XenoEntity boss)
                {
                    ACTIVE.remove(boss);
                }
            }
        );
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(XenoRenderer::disconnect));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> release());
        WorldRenderEvents.START.register(ctx -> terrainDepthCaptured = false);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> captureTerrainDepth());
        WorldRenderEvents.END.register(XenoRenderer::render);
    }

    // Capture vanilla depth before clouds. Iris may still be drawing to its own framebuffer.
    private static void captureTerrainDepth()
    {
        Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
        if (ACTIVE.isEmpty() || !matchesSize(main) || GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) != main.fbo)
        {
            return;
        }
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        copyScene(scene.getDepthAttachment());
        RenderSystem.bindTexture(texture);
        terrainDepthCaptured = true;
    }

    private static void disconnect()
    {
        ACTIVE.clear();
        release();
    }

    private static boolean matchesSize(Framebuffer main)
    {
        return scene != null && scene.textureWidth == main.textureWidth && scene.textureHeight == main.textureHeight;
    }

    private static void copyScene(int texture)
    {
        RenderSystem.bindTexture(texture);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, scene.textureWidth, scene.textureHeight);
    }

    private static void release()
    {
        if (scene != null)
        {
            scene.delete();
        }
        if (body != null)
        {
            body.delete();
        }
        if (farSide != null)
        {
            farSide.delete();
        }
        if (limb != null)
        {
            limb.close();
        }
        scene = body = farSide = null;
        limb = null;
        if (surface != null)
        {
            surface.close();
        }
        surface = null;
        surfaceOwner = null;
    }

    private static void render(WorldRenderContext ctx)
    {
        ACTIVE.removeIf(e -> e.isRemoved() || e.getWorld() != ctx.world());
        if (ACTIVE.isEmpty() || shadow == null || sky == null || xeno == null)
        {
            release();
            return;
        }
        Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int unit = GlStateManager._getActiveTexture();
        int[] textures = new int[5];
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        for (int i = textures.length - 1; i >= 0; i--)
        {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
            textures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean test = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int func = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        try
        {
            if (!matchesSize(main))
            {
                release();
                scene = new SimpleFramebuffer(main.textureWidth, main.textureHeight, true, MinecraftClient.IS_SYSTEM_MAC);
                body = new SimpleFramebuffer(main.textureWidth, main.textureHeight, true, MinecraftClient.IS_SYSTEM_MAC);
                body.setClearColor(0, 0, 0, 0);
                terrainDepthCaptured = false;
            }
            main.beginWrite(true);
            if (!terrainDepthCaptured)
            {
                copyScene(scene.getDepthAttachment());
            }
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            Vec3d camera = ctx.camera().getPos();
            Matrix4f clip = new Matrix4f(ctx.projectionMatrix()).mul(ctx.matrixStack().peek().getPositionMatrix());
            Matrix4f inverseClip = new Matrix4f(clip).invert();
            drawSky(ctx.world().getTime() + (double) ctx.tickDelta(), inverseClip);
            ACTIVE.sort(Comparator.comparingDouble((XenoEntity e) -> e.squaredDistanceTo(camera)).reversed());
            for (XenoEntity boss : ACTIVE)
            {
                XenoSnapshot state = boss.snapshot();
                if (state != null)
                {
                    draw(main, ctx, boss, state, clip, inverseClip);
                }
            }
        } finally
        {
            xeno.unbind();
            shadow.unbind();
            GlStateManager._glUseProgram(program);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            if (cull)
            {
                RenderSystem.enableCull();
            }
            if (blend)
            {
                RenderSystem.enableBlend();
            }
            if (!test)
            {
                RenderSystem.disableDepthTest();
            }
            RenderSystem.depthFunc(func);
            RenderSystem.depthMask(write);
            for (int i = 0; i < textures.length; i++)
            {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
                RenderSystem.bindTexture(textures[i]);
            }
            RenderSystem.activeTexture(unit);
        }
    }

    // The sky persists across closed portals and is part of the refracted scene.
    private static void drawSky(double now, Matrix4f inverseClip)
    {
        float atmosphere = 0;
        double elapsed = 0;
        for (XenoEntity boss : ACTIVE)
        {
            if (boss.snapshot() != null)
            {
                atmosphere = Math.max(atmosphere, boss.atmosphere(now));
                elapsed = Math.max(elapsed, boss.elapsed(now));
            }
        }
        if (atmosphere > 0)
        {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            copyScene(scene.getColorAttachment());
            sky.getUniformOrDefault("InverseClip").set(inverseClip);
            sky.getUniformOrDefault("Wide").set(XenoMotion.WIDE.toVector3f());
            sky.getUniformOrDefault("High").set(XenoMotion.HIGH.toVector3f());
            sky.getUniformOrDefault("SkyRay").set(XenoMotion.SKY_RAY.toVector3f());
            sky.getUniformOrDefault("Phase").set((float) (elapsed / SharedConstants.TICKS_PER_SECOND), atmosphere);
            fullscreen(sky);
        }
    }

    private static void draw(Framebuffer main, WorldRenderContext ctx, XenoEntity boss, XenoSnapshot state, Matrix4f clip, Matrix4f inverseClip)
    {
        XenoMotion motion = state.motion();
        long tick = ctx.world().getTime();
        double age = tick - motion.start() + ctx.tickDelta();
        float opening = (float) motion.open(age);
        if (opening < .001)
        {
            return;
        }
        XenoRenderFrame frame = boss.renderFrame(tick, ctx.tickDelta());
        boolean hand = motion.hand();
        if (frame == null || (hand ? frame.pose() == null : frame.gaze() == null))
        {
            return;
        }
        XenoSite site = state.site();
        Vec3d origin = site.origin();
        XenoMoveEffects.record(boss, frame, origin, ctx.world());
        float seconds = (float) motion.seconds(age);
        Vec3d eye = motion.sky() ? site.normal().multiply(XenoEyeGeometry.SKY_DISTANCE) : ctx.camera().getPos().subtract(origin);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        copyScene(scene.getColorAttachment());
        xeno.getUniformOrDefault("Sky").set(motion.sky() ? 1f : 0f);
        xeno.getUniformOrDefault("InverseClip").set(inverseClip);
        xeno.getUniformOrDefault("Camera").set(eye.toVector3f());
        xeno.getUniformOrDefault("ClearRatio").set((float) XenoArm.CLEAR_WIDTH_RATIO, (float) XenoArm.CLEAR_HEIGHT_RATIO);
        xeno.addSampler("Body", body.getColorAttachment());
        xeno.addSampler("SkinDepth", body.getDepthAttachment());
        XenoMotion.Pose pose = hand ? frame.pose() : null;
        Vec3d mouth = site.center().subtract(origin);
        xeno.getUniformOrDefault("Mouth").set(mouth.toVector3f());
        xeno.getUniformOrDefault("Normal").set(site.normal().toVector3f());
        xeno.getUniformOrDefault("Right").set(site.right().toVector3f());
        xeno.getUniformOrDefault("Radii").set((hand ? Vec3d.ZERO : motion.sky() ? XenoEyeGeometry.SKY_RADII : XenoEyeGeometry.RADII).toVector3f());
        XenoEyeGeometry globe = hand ? null : XenoEyeGeometry.sample(state, age, frame.gaze());
        double planeDistance = (hand ? pose.wrist() : globe.pupil()).subtract(site.center()).dotProduct(site.normal());
        float ripple = (float) Math.exp(-Math.pow(planeDistance / (hand ? 7 : .88), 2));
        float width = hand ? XenoArm.HALF_WIDTH : motion.sky() ? XenoEyeGeometry.SKY_WIDTH : XenoEyeGeometry.HALF_WIDTH;
        float height = hand ? XenoArm.HALF_HEIGHT : motion.sky() ? XenoEyeGeometry.SKY_HEIGHT : XenoEyeGeometry.HALF_HEIGHT;
        xeno.getUniformOrDefault("Door").set(width, height, ripple);
        if (globe != null)
        {
            xeno.getUniformOrDefault("Gaze").set((float) globe.u(), (float) globe.v());
            xeno.getUniformOrDefault("Eye").set(globe.center().subtract(origin).toVector3f());
        }
        XenoVisual visual = frame.visual();
        Vec3d aim = !motion.sky() && (globe != null || visual.palm.lengthSquared() > 0) ? boss.impact(globe == null ? visual.source : globe.pupil(), visual.aim) : visual.aim;
        XenoMoveEffects.bind(xeno, ctx.world(), boss, motion, origin, age, seconds, opening, visual, aim, pose, frame.contacts());
        if (motion.sky())
        {
            xeno.addSampler("Surface", scene.getColorAttachment());
            fullscreen(xeno);
            return;
        }
        RenderSystem.depthMask(true);
        body.clear(MinecraftClient.IS_SYSTEM_MAC);
        body.beginWrite(true);
        float veil = 0;
        if (pose != null)
        {
            Vec3d elbow = pose.arm().elbow().subtract(origin);
            Vec3d hem = pose.arm().shoulder().subtract(origin).lerp(elbow, .48);
            xeno.getUniformOrDefault("Elbow").set(elbow.toVector3f());
            veil = (float) (XenoMotion.ease(pose.travel() / .16) * (.68 - .27 * pose.travel()));
            xeno.getUniformOrDefault("Hem").set(hem.toVector3f());
            shadow.getUniformOrDefault("Clip").set(clip);
            shadow.getUniformOrDefault("InverseClip").set(inverseClip);
            shadow.getUniformOrDefault("Camera").set(eye.toVector3f());
            shadow.getUniformOrDefault("Time").set(seconds);
            drawHand(ctx.world(), boss, motion, pose, frame.contacts(), origin, age, seconds, visual);
        }

        // Composite after shader-pack resolve, retaining terrain and hand depth
        // independently. Only the closest skin contributes even at bent joints.
        main.beginWrite(true);
        RenderSystem.depthMask(false);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        RenderSystem.bindTexture(body.getColorAttachment());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        xeno.getUniformOrDefault("HandScale").set((float) XenoMotion.HAND_SCALE);
        xeno.getUniformOrDefault("Veil").set(veil);
        xeno.getUniformOrDefault("Interior").set(hand ? interior(pose, ctx.camera().getPos()) : 0f);
        updateSurface(boss);
        xeno.addSampler("Surface", surface.getGlId());
        xeno.getUniformOrDefault("HeightBias").set((float) HEIGHT_BIAS);
        xeno.getUniformOrDefault("Offset").set(origin.subtract(Vec3d.of(boss.getBlockPos())).toVector3f());
        fullscreen(xeno);
    }

    private static void drawHand(World world, XenoEntity boss, XenoMotion motion, XenoMotion.Pose pose, XenoDigits.ContactData[] contacts, Vec3d origin, double age, float seconds, XenoVisual visual)
    {
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        XenoHandMesh.Floor floor = visual.floor ? new XenoHandMesh.Floor(world, motion.a().lerp(motion.c(), .5).lerp(motion.b(), .5).y) : null;
        Vec3d ray = XenoMotion.SKY_RAY;
        double plane = ray.dotProduct(XenoArm.MOUTH);
        shadow.getUniformOrDefault("XenoPlane").set((float) -ray.x, (float) -ray.y, (float) -ray.z, (float) plane);
        shadow.getUniformOrDefault("Mouth").set(XenoArm.MOUTH.toVector3f());
        shadow.getUniformOrDefault("Clearance").set((float) XenoArm.CLEAR_X, (float) XenoArm.CLEAR_Y);
        shadow.getUniformOrDefault("MaterialDepth").set(XenoSkin.MATERIAL_DEPTH);
        shadow.getUniformOrDefault("UpperArm").set((float) XenoArm.FOREARM_LENGTH, (float) XenoArm.UPPER_LENGTH);
        shadow.addSampler("Depth", scene.getDepthAttachment());
        // Ghost poses test terrain depth and leave the current skin unobstructed.
        if (!visual.ghosts.isEmpty())
        {
            RenderSystem.depthMask(false);
            for (XenoVisual.Ghost layer : visual.ghosts)
            {
                double lag = layer.lag();
                if (lag > age)
                {
                    continue;
                }
                XenoMoveEffects.PoseSample ghostSample = XenoMoveEffects.samplePose(boss, age - lag);
                if (ghostSample == null)
                {
                    continue;
                }
                XenoMotion.Pose ghost = ghostSample.pose();
                double distance = ghost.local(0, 9, 0).distanceTo(pose.local(0, 9, 0));
                float density = (float) (XenoMotion.ease(distance / lag / 2) * layer.density());
                if (density > .025)
                {
                    drawSkin(buffer, origin, ghost, seconds - lag / SharedConstants.TICKS_PER_SECOND, density, floor, ghostSample.contacts(), age - lag >= motion.timeline().end());
                }
            }
            RenderSystem.depthMask(true);
        }
        if (pose.travel() > 0)
        {
            drawSkin(buffer, origin, pose, seconds, 1, floor, contacts, age >= motion.timeline().end());
        }
    }

    private static float interior(XenoMotion.Pose pose, Vec3d camera)
    {
        Vec3d delta = camera.subtract(pose.local(0, 3.86, 0));
        double x = delta.dotProduct(pose.across()) / 6.55;
        double y = delta.dotProduct(pose.down()) / 6.9;
        double z = delta.dotProduct(pose.palm()) / 3.08;
        double radius = Math.sqrt(x * x + y * y + z * z);
        XenoArm arm = pose.arm();
        Vec3d axis = arm.elbow().subtract(arm.wrist());
        double t = MathHelper.clamp(camera.subtract(arm.wrist()).dotProduct(axis) / axis.lengthSquared(), 0, 1);
        double fore = camera.distanceTo(arm.wrist().lerp(arm.elbow(), t)) / (3.23 + 3.1 * XenoMotion.ease(t / .7));
        double fog = XenoMotion.ease((1.18 - Math.min(radius, fore)) / .42);
        return (float) (fog * XenoMotion.ease(pose.travel() / .24));
    }

    private static void fullscreen(ShaderProgram shader)
    {
        RenderSystem.depthMask(false);
        shader.addSampler("Scene", scene.getColorAttachment());
        shader.addSampler("Depth", scene.getDepthAttachment());
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
        b.vertex(-1, -1, -1).next();
        b.vertex(1, -1, -1).next();
        b.vertex(1, 1, -1).next();
        b.vertex(-1, 1, -1).next();
        shader.bind();
        BufferRenderer.draw(b.end());
        shader.unbind();
    }

    private static void drawSkin(BufferBuilder buffer, Vec3d origin, XenoMotion.Pose pose, double seconds, float density, XenoHandMesh.Floor floor, XenoDigits.ContactData[] contacts, boolean wrappingOut)
    {
        Vec3d wrist = pose.wrist().subtract(origin);
        shadow.getUniformOrDefault("Wrist").set(wrist.toVector3f());
        shadow.getUniformOrDefault("Thumb").set(pose.frame().thumb().toVector3f());
        shadow.getUniformOrDefault("Along").set(pose.down().toVector3f());
        shadow.getUniformOrDefault("Density").set(density);
        BufferBuilder.BuiltBuffer mesh = new XenoHandMesh(origin, pose, seconds, floor, contacts, wrappingOut).build(buffer);
        if (density < 1)
        {
            // Trails have no optical volume and never write depth.
            shadow.addSampler("FarSide", scene.getDepthAttachment());
            shadow.getUniformOrDefault("BackPass").set(0f);
            shadow.bind();
            BufferRenderer.draw(mesh);
            shadow.unbind();
            return;
        }
        if (limb == null)
        {
            limb = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            farSide = new SimpleFramebuffer(body.textureWidth, body.textureHeight, true, MinecraftClient.IS_SYSTEM_MAC);
        }
        // Reuse the exact posed vertices. Reversing clip Z finds the furthest
        // crossing with the usual LEQUAL test, even on a folded hand.
        limb.bind();
        try
        {
            limb.upload(mesh);
            farSide.clear(MinecraftClient.IS_SYSTEM_MAC);
            farSide.beginWrite(true);
            shadow.addSampler("FarSide", scene.getDepthAttachment());
            shadow.getUniformOrDefault("BackPass").set(1f);
            shadow.bind();
            limb.draw();
            shadow.unbind();
            body.beginWrite(true);
            shadow.addSampler("FarSide", farSide.getDepthAttachment());
            shadow.getUniformOrDefault("BackPass").set(0f);
            shadow.bind();
            limb.draw();
            shadow.unbind();
        } finally
        {
            VertexBuffer.unbind();
        }
    }
}
