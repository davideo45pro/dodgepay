package net.dodgepay;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import com.mojang.brigadier.arguments.StringArgumentType;

import java.util.*;
import java.util.regex.*;

public class DodgePay implements ClientModInitializer {
    private static final String AMOUNT = "\\$?\\s?(?<amount>[\\d.,]+\\s?[KkMmBb]?)";
    private static final String NAME = "(?<name>\\.?\\w{3,16})";
    // Anchored with ^ so a player typing a fake message in chat does not trigger it
    private static final List<Pattern> PATTERNS = List.of(
        Pattern.compile("^" + AMOUNT + " has been received from " + NAME),
        Pattern.compile("^(?:You(?:'ve| have)? )?[Rr]eceived " + AMOUNT + " from " + NAME),
        Pattern.compile("^" + NAME + " (?:has )?(?:paid|sent) you " + AMOUNT));

    private record Pay(String name, String amount, int tier) {}
    private final Deque<Pay> queue = new ArrayDeque<>();
    private Pay current;
    private long start;

    @Override
    public void onInitializeClient() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) handle(message.getString().replaceAll("§.", "").trim());
        });
        // Test without real money: /dptest 100k
        ClientCommandRegistrationCallback.EVENT.register((d, a) -> d.register(
            ClientCommandManager.literal("dptest").then(
                ClientCommandManager.argument("amount", StringArgumentType.word()).executes(c -> {
                    add("TestPlayer", StringArgumentType.getString(c, "amount"));
                    return 1;
                }))));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dodgepay", "hud"),
            (g, delta) -> render(g));
    }

    private void handle(String text) {
        for (Pattern p : PATTERNS) {
            Matcher m = p.matcher(text);
            if (m.find()) { add(m.group("name"), m.group("amount")); return; }
        }
    }

    private void add(String name, String raw) {
        String s = raw.toUpperCase().replace(",", "").replace(" ", "").replaceAll("\\.$", "");
        double mult = s.endsWith("K") ? 1e3 : s.endsWith("M") ? 1e6 : s.endsWith("B") ? 1e9 : 1;
        if (mult > 1) s = s.substring(0, s.length() - 1);
        double v;
        try { v = Double.parseDouble(s) * mult; } catch (NumberFormatException e) { return; }
        if (v < 10_000) return;
        int tier = v >= 1e8 ? 5 : v >= 1e7 ? 4 : v >= 1e6 ? 3 : v >= 1e5 ? 2 : 1;
        queue.add(new Pay(name, raw.toUpperCase(), tier));
    }

    private void sound(SoundEvent s) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, 1f, 1f));
    }

    private void render(GuiGraphics g) {
        long now = System.currentTimeMillis();
        if (current == null) {
            current = queue.poll();
            if (current == null) return;
            start = now;
            sound(SoundEvents.PLAYER_LEVELUP);
            if (current.tier >= 2) sound(SoundEvents.GENERIC_EXPLODE.value());
            if (current.tier >= 3) sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE);
            if (current.tier >= 4) sound(SoundEvents.LIGHTNING_BOLT_THUNDER);
            if (current.tier >= 5) sound(SoundEvents.ENDER_DRAGON_GROWL);
        }
        int t = current.tier;
        float time = (now - start) / 1000f;
        float duration = 2 + t * 1.5f;
        if (time > duration) { current = null; return; }

        int w = g.guiWidth(), h = g.guiHeight();
        String line = current.name + " paid you $" + current.amount.replace("$", "");

        if (t == 1) { // 10K: sliding notification
            var font = Minecraft.getInstance().font;
            int bw = font.width(line) + 16;
            float slide = Math.min(1, Math.min(time, duration - time) * 4);
            int x = w - (int) (bw * slide);
            g.fill(x, 10, x + bw, 32, 0xDD111111);
            g.fill(x, 10, x + 3, 32, 0xFF55FF55);
            g.drawString(font, line, x + 9, 17, 0xFFFFFFFF);
            return;
        }

        int cx = w / 2, cy = h / 3;
        if (t >= 4 && time % 0.8f < 0.1f) g.fill(0, 0, w, h, 0x66FFFFFF); // lightning flash

        // explosion; from 1M several explosions around the screen
        int bursts = t == 2 ? 1 : (t - 2) * 4;
        for (int b = 0; b < bursts; b++) {
            Random r = new Random(b * 31L + 7);
            int bx = b == 0 ? cx : r.nextInt(w);
            int by = b == 0 ? cy : r.nextInt(h);
            float age = time - b * 0.2f;
            if (age < 0) continue;
            if (t >= 3) age %= 1.5f;
            if (age > 1.5f) continue;
            for (int i = 0; i < 60; i++) {
                double angle = r.nextDouble() * Math.PI * 2;
                double speed = 30 + r.nextDouble() * 110;
                int x = bx + (int) (Math.cos(angle) * speed * age);
                int y = by + (int) (Math.sin(angle) * speed * age + 40 * age * age);
                int color = t == 2 ? (i % 2 == 0 ? 0xFFFF5500 : 0xFFFFDD00) : rainbow(i / 60f);
                g.fill(x, y, x + 3, y + 3, color);
            }
        }

        if (t >= 3) { // money rain
            Random r = new Random(99);
            for (int i = 0; i < (t - 2) * 30; i++) {
                int x = r.nextInt(w);
                int y = (int) ((r.nextInt(h) + time * (60 + r.nextInt(90))) % h);
                text(g, "$", x, y, 1.5f, t == 5 ? rainbow(i / 20f) : 0xFF55FF55);
            }
        }

        // name zooms in; shakes on the big tiers
        float scale = (t == 2 ? 2f : 2.5f + (t - 3) * 0.4f) * Math.min(1, time * 4);
        scale = Math.min(scale, (w - 20f) / Minecraft.getInstance().font.width(line));
        int shake = t >= 4 ? (int) (Math.sin(time * 60) * (t - 2)) : 0;
        int color = t >= 5 ? rainbow(time) : t >= 3 ? 0xFFFFD700 : 0xFFFF8800;
        text(g, line, cx + shake, cy, scale, color);
        if (t >= 3) {
            String title = t == 5 ? "GODLIKE DONATION!" : t == 4 ? "LEGENDARY!" : "MILLIONAIRE!";
            text(g, title, cx - shake, cy - 35, 2f, rainbow(time * 2));
        }
    }

    private void text(GuiGraphics g, String s, int x, int y, float scale, int color) {
        var font = Minecraft.getInstance().font;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.drawString(font, s, -font.width(s) / 2, -4, color);
        g.pose().popMatrix();
    }

    private static int rainbow(float hue) {
        return 0xFF000000 | java.awt.Color.HSBtoRGB(hue, 0.8f, 1f);
    }
}
