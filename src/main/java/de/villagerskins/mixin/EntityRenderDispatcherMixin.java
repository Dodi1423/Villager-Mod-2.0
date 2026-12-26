package de.villagerskins.mixin;

import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.Minecraft;
import javax.imageio.ImageIO;
import java.util.Optional;
import java.util.HashMap;
import java.io.InputStream;
import java.io.IOException;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    // Keine Namensliste: Jedes Bild in textures/skins ist automatisch ein Name.
    // nina.png -> Namensschild "Nina". Merkt sich das Ergebnis pro Name.
    @Unique
    private static final Map<String, Optional<PlayerSkin>> villagerskins$cache = new HashMap<>();

    @Unique
    private static Optional<PlayerSkin> villagerskins$lade(String name) {
        // Nur Buchstaben ohne Umlaute, Zahlen und _
        if (!name.matches("[A-Za-z0-9_]+")) return Optional.empty();

        Identifier id = Identifier.fromNamespaceAndPath(
                "villagerskins", "skins/" + name.toLowerCase(Locale.ROOT));
        Identifier datei = Identifier.fromNamespaceAndPath(
                "villagerskins", "textures/" + id.getPath() + ".png");

        var resource = Minecraft.getInstance().getResourceManager().getResource(datei);
        if (resource.isEmpty()) return Optional.empty();

        // Schmale Arme erkennen: Spalte 54 des Skins ist dann (fast) leer
        PlayerModelType arme = PlayerModelType.SLIM;
        try (InputStream in = resource.get().open()) {
            BufferedImage bild = ImageIO.read(in);
            int sichtbar = 0;
            for (int y = 20; y < 32; y++) {
                if ((bild.getRGB(54, y) >>> 24) != 0) sichtbar++;
            }
            if (sichtbar >= 6) arme = PlayerModelType.WIDE;
        } catch (IOException e) {
            return Optional.empty();
        }

        return Optional.of(PlayerSkin.insecure(
                new ClientAsset.ResourceTexture(id), null, null, arme));
    }

    @Inject(method = "extractEntity", at = @At("RETURN"), cancellable = true)
    private void villagerskins$alsSpielerZeichnen(Entity entity, float partialTicks,
                                                  CallbackInfoReturnable<EntityRenderState> cir) {
        if (!(entity instanceof Villager villager) || villager.getCustomName() == null) return;

        String name = villager.getCustomName().getString();
        Optional<PlayerSkin> skin = villagerskins$cache.computeIfAbsent(
                name, EntityRenderDispatcherMixin::villagerskins$lade);
        if (skin.isEmpty()) return; // kein Bild: normaler Villager
        if (!(cir.getReturnValue() instanceof LivingEntityRenderState alt)) return;

        AvatarRenderState neu = new AvatarRenderState();
        kopiere(alt, neu);

        neu.skin = skin.get();

        if (neu.isBaby) {
            neu.isBaby = false;
            neu.scale *= 0.5F;
        }
        cir.setReturnValue(neu);
    }

    // Uebernimmt Position, Drehung, Laufanimation, Licht, Namensschild usw.
    private static void kopiere(LivingEntityRenderState von, LivingEntityRenderState nach) {
        for (Class<?> c = LivingEntityRenderState.class; c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    f.set(nach, f.get(von));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
    }
}
