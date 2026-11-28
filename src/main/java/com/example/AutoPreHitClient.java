package com.example.autoprehit;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.SwordItem;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import org.lwjgl.glfw.GLFW;

public class AutoPreHitClient implements ClientModInitializer {

    private static KeyBinding toggleKey;
    private static boolean enabled = false;
    // Aynı hedefe tekrar tekrar vurmamak için: sadece hitbox'a YENİ girişte tetiklenir.
    private static int lastTargetId = -1;

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autoprehit.toggle",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "category.autoprehit"
        ));
        ClientTickEvents.END_CLIENT_TICK.register(AutoPreHitClient::onTick);

        // Klavyesiz cihazlar (telefon/tablet) için: sohbete /autoprehit yazınca aç/kapa.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("autoprehit").executes(ctx -> {
                    toggle(MinecraftClient.getInstance());
                    return 1;
                })));
    }

    private static void toggle(MinecraftClient client) {
        enabled = !enabled;
        lastTargetId = -1;
        if (client.player != null) {
            client.player.sendMessage(
                    Text.literal("Auto PreHit: " + (enabled ? "AÇIK" : "KAPALI")), true);
        }
    }

    private static void onTick(MinecraftClient client) {
        while (toggleKey.wasPressed()) {
            toggle(client);
        }

        ClientPlayerEntity player = client.player;
        ClientPlayNetworkHandler net = client.getNetworkHandler();
        if (!enabled || player == null || net == null
                || client.world == null || client.interactionManager == null
                || client.currentScreen != null) {
            return;
        }

        if (!(client.crosshairTarget instanceof EntityHitResult hit)) {
            lastTargetId = -1;
            return;
        }
        Entity target = hit.getEntity();
        if (!(target instanceof LivingEntity) || !target.isAlive()) {
            lastTargetId = -1;
            return;
        }
        if (target.getId() == lastTargetId) return;   // bu hedefe zaten vuruldu
        if (player.isUsingItem()) return;              // yemek/yay vb. kullanırken karışma

        PlayerInventory inv = player.getInventory();
        int prevSlot = inv.selectedSlot;

        // Elinde zaten kılıç varsa normal oyun: dokunma.
        if (inv.getStack(prevSlot).getItem() instanceof SwordItem) {
            lastTargetId = target.getId();
            return;
        }

        int swordSlot = findBestSword(inv);
        if (swordSlot < 0) return;

        lastTargetId = target.getId();

        // Aynı tick içinde: kılıca geç -> vur -> eski slota dön.
        inv.selectedSlot = swordSlot;
        net.sendPacket(new UpdateSelectedSlotC2SPacket(swordSlot));
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
        inv.selectedSlot = prevSlot;
        net.sendPacket(new UpdateSelectedSlotC2SPacket(prevSlot));
    }

    private static int findBestSword(PlayerInventory inv) {
        int best = -1;
        float bestDamage = -1f;
        for (int i = 0; i < 9; i++) {
            if (inv.getStack(i).getItem() instanceof SwordItem sword
                    && sword.getAttackDamage() > bestDamage) {
                bestDamage = sword.getAttackDamage();
                best = i;
            }
        }
        return best;
    }
}
