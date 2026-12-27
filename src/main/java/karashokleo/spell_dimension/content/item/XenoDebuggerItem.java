package karashokleo.spell_dimension.content.item;

import karashokleo.spell_dimension.content.entity.xeno.XenoEntity;
import karashokleo.spell_dimension.content.network.XenoDebugPacket;
import karashokleo.spell_dimension.init.AllEntities;
import karashokleo.spell_dimension.init.AllPackets;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.item.v1.FabricItemSettings;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;

import static karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay.PATH_RANGE;
import static karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay.PATH_RANGE_SQUARED;

public final class XenoDebuggerItem extends Item
{
    public XenoDebuggerItem()
    {
        super(new FabricItemSettings().maxCount(1));
    }

    @Override
    public boolean hasGlint(ItemStack stack)
    {
        return true;
    }

    // Handle the debugger before a villager or container opens its own screen.
    public void registerInteractions()
    {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> interact(player, hand, entity instanceof LivingEntity living ? living : player));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> interact(player, hand, player));
    }

    private ActionResult interact(PlayerEntity player, Hand hand, LivingEntity target)
    {
        if (player.isSpectator() || !player.getStackInHand(hand).isOf(this))
        {
            return ActionResult.PASS;
        }
        boolean client = player.getWorld().isClient;
        if (client)
        {
            XenoDebugPacket.Operation operation = player.isSneaking() ? XenoDebugPacket.Operation.TARGET : XenoDebugPacket.Operation.MENU;
            AllPackets.toServer(new XenoDebugPacket(operation, target.getId(), null));
        }
        return ActionResult.success(client);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand)
    {
        return new TypedActionResult<>(interact(user, hand, user), user.getStackInHand(hand));
    }

    @Nullable
    public static XenoEntity nearest(ServerPlayerEntity player)
    {
        return player.getServerWorld().getEntitiesByType(
            AllEntities.XENO,
            player.getBoundingBox().expand(PATH_RANGE),
            boss -> boss.isAlive() && boss.inCombat() && boss.squaredDistanceTo(player) <= PATH_RANGE_SQUARED
        ).stream().min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
    }
}
