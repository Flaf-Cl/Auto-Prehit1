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
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.SwordItem;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

public class AutoPreHitClient implements ClientModInitializer {

    private static KeyBinding toggleKey;
    private static final SoundEvent TOGGLE_ON = SoundEvent.of(new Identifier("autoprehit", "toggle_on"));
    private static final SoundEvent TOGGLE_OFF = SoundEvent.of(new Identifier("autoprehit", "toggle_off"));

    private static boolean enabled = false;
    private static int lastTargetId = -1;
    private static int prevSlot = -1;
    private static int swordSlot = -1;

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autoprehit.toggle",
                InputUtil.Type.KEYSYM,
                82,
                "category.autoprehit"
        ));

        ClientTickEvents.START_CLIENT_TICK.register(AutoPreHitClient::onTick);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("autoprehit").executes(ctx -> {
                    toggle(MinecraftClient.getInstance());
                    return 1;
                })));
    }

    private static void toggle(MinecraftClient client) {
        enabled = !enabled;
        lastTargetId = -1;
        client.getSoundManager().play(
                PositionedSoundInstance.master(enabled ? TOGGLE_ON : TOGGLE_OFF, 1.0f, 1.0f));
        if (!enabled) {
            restore(client);
        }
    }

    private static void restore(MinecraftClient client) {
        if (prevSlot < 0) {
            return;
        }
        ClientPlayerEntity player = client.player;
        ClientPlayNetworkHandler net = client.getNetworkHandler();
        if (player != null && net != null && player.getInventory().selectedSlot == swordSlot) {
            player.getInventory().selectedSlot = prevSlot;
            net.sendPacket(new UpdateSelectedSlotC2SPacket(prevSlot));
        }
        prevSlot = -1;
        swordSlot = -1;
    }

    private static void onTick(MinecraftClient client) {
        while (toggleKey.wasPressed()) {
            toggle(client);
        }

        ClientPlayerEntity player = client.player;
        ClientPlayNetworkHandler net = client.getNetworkHandler();

        if (player == null || net == null || client.world == null || client.interactionManager == null) {
            prevSlot = -1;
            swordSlot = -1;
            lastTargetId = -1;
            return;
        }

        if (!enabled || client.currentScreen != null) {
            restore(client);
            return;
        }

        PlayerInventory inv = player.getInventory();

        // Mod kılıca geçtiyse ama sen elle slot değiştirdiysen karışmasın
        if (prevSlot >= 0 && inv.selectedSlot != swordSlot) {
            prevSlot = -1;
            swordSlot = -1;
        }

        Entity target = null;
        HitResult hit = client.crosshairTarget;
        if (hit instanceof EntityHitResult entityHit) {
            Entity e = entityHit.getEntity();
            if (e instanceof LivingEntity && e.isAlive()) {
                target = e;
            }
        }

        // Hitbox'tan çıktı -> eski eşyaya dön
        if (target == null) {
            restore(client);
            lastTargetId = -1;
            return;
        }

        // Aynı hedefteyiz, kılıç elde kalsın
        if (target.getId() == lastTargetId) {
            return;
        }

        // Yeni hedef: önce eskiyi geri al
        restore(client);

        if (player.isUsingItem()) {
            return;
        }

        int current = inv.selectedSlot;
        if (inv.getStack(current).getItem() instanceof SwordItem) {
            lastTargetId = target.getId();
            return;
        }

        int sword = findBestSword(inv);
        if (sword < 0) {
            return;
        }

        lastTargetId = target.getId();
        prevSlot = current;
        swordSlot = sword;

        // Fişekten kılıca geç, kılıçla vur, hitbox'tan çıkana kadar kılıçta kal
        inv.selectedSlot = sword;
        net.sendPacket(new UpdateSelectedSlotC2SPacket(sword));
        client.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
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
