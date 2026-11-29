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
import net.minecraft.item.Item;
import net.minecraft.item.SwordItem;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

public class AutoPreHitClient implements ClientModInitializer {

    private static KeyBinding toggleKey;
    private static boolean enabled = false;
    private static int lastTargetId = -1;

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autoprehit.toggle",
                InputUtil.Type.KEYSYM,
                82, // R
                "category.autoprehit"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(AutoPreHitClient::onTick);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("autoprehit").executes(ctx -> {
                    toggle();
                    return 1;
                })));
    }

    // Açıp kapatırken ekrana HİÇBİR yazı yazmıyor.
    private static void toggle() {
        enabled = !enabled;
        lastTargetId = -1;
    }

    private static void onTick(MinecraftClient client) {
        while (toggleKey.wasPressed()) {
            toggle();
        }

        ClientPlayerEntity player = client.player;
        ClientPlayNetworkHandler net = client.getNetworkHandler();

        if (!enabled || player == null || net == null
                || client.world == null || client.interactionManager == null
                || client.currentScreen != null) {
            return;
        }

        HitResult hit = client.crosshairTarget;
        if (!(hit instanceof EntityHitResult entityHit)) {
            lastTargetId = -1;
            return;
        }

        Entity target = entityHit.getEntity();
        if (!(target instanceof LivingEntity) || !target.isAlive()) {
            lastTargetId = -1;
            return;
        }

        // Aynı hedefe tekrar tekrar vurma
        if (target.getId() == lastTargetId) {
            return;
        }

        if (player.isUsingItem()) {
            return;
        }

        PlayerInventory inv = player.getInventory();
        int prevSlot = inv.selectedSlot;

        // Zaten elimizde kılıç varsa normal vuruş yeter
        if (inv.getStack(prevSlot).getItem() instanceof SwordItem) {
            lastTargetId = target.getId();
            return;
        }

        int swordSlot = findBestSword(inv);
        if (swordSlot < 0) {
            return;
        }

        lastTargetId = target.getId();

        // Fişekten anında kılıca geç -> kılıçla vur -> eski slota dön
        inv.selectedSlot = swordSlot;
        net.sendPacket(new UpdateSelectedSlotC2SPacket(swordSlot));

        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);

        inv.selectedSlot = prevSlot;
        net.sendPacket(new UpdateSelectedSlotC2SPacket(prevSlot));
    }

    private static int findBestSword(PlayerInventory inv) {
        int best = -1;
        float bestDamage = -1.0f;
        for (int i = 0; i < 9; i++) {
            Item item = inv.getStack(i).getItem();
            if (item instanceof SwordItem sword) {
                float dmg = sword.getAttackDamage();
                if (dmg > bestDamage) {
                    bestDamage = dmg;
                    best = i;
                }
            }
        }
        return best;
    }
}
