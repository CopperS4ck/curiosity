package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.gauntlet.Gauntlets;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Optional runtime integration with Punchy via {@code punchy.api.PunchyApi}.
 * Zero compile-time dependency and zero overhead when Punchy is not installed.
 */
public final class PunchyCompat {
    private static final String MOD_ID = "punchy";
    private static final String REG_ID = VanillaIdeas.ID + ":punchy_compat";
    private static final AvatarRenderState RENDER_STATE = new AvatarRenderState();

    private static final String HORN_COMPAT_JSON = """
        {
          "customGroups": [
            {
              "name": "CURIOSITY_HORNS",
              "items": [
                "vanilla_ideas:raiders_horn"
              ]
            }
          ],
          "item": {
            "CURIOSITY_HORNS": {
              "customAnimation": [
                {
                  "type": "useitem",
                  "name": "use_horn",
                  "trigger_on_input": true,
                  "items": [
                    "vanilla_ideas:raiders_horn"
                  ]
                },
                {
                  "type": "inspect",
                  "name": "use_horn",
                  "items": [
                    "vanilla_ideas:raiders_horn"
                  ]
                }
              ]
            }
          },
          "itemSpecific": {
            "vanilla_ideas:raiders_horn": {
              "customAnimation": [
                {
                  "type": "useitem",
                  "name": "use_horn",
                  "trigger_on_input": true
                },
                {
                  "type": "inspect",
                  "name": "use_horn"
                }
              ]
            }
          }
        }
        """;

    private static volatile Method clipRequestNamed;
    private static volatile Method clipRequestHand;
    private static volatile Method clipRequestProtect;
    private static volatile Method clipRequestPriority;
    private static volatile Method apiPlayClip;

    private PunchyCompat() {}

    public static void register() {
        if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
            return;
        }
        try {
            ClassLoader cl = PunchyCompat.class.getClassLoader();
            Class<?> api = Class.forName("punchy.api.PunchyApi", false, cl);
            Class<?> itemKindLook = Class.forName("punchy.api.PunchyApi$ItemKindLook", false, cl);
            Class<?> heldItemLook = Class.forName("punchy.api.PunchyApi$HeldItemLook", false, cl);
            Class<?> handCondition = Class.forName("punchy.api.PunchyApi$HandCondition", false, cl);
            Class<?> armDrawHandler = Class.forName("punchy.api.PunchyApi$ArmDrawHandler", false, cl);
            Class<?> clipRequest = Class.forName("punchy.api.PunchyApi$ClipRequest", false, cl);

            Object noStack = api.getField("NO_STACK").get(null);
            Method registerItemKind = api.getMethod("itemKind", String.class, itemKindLook);
            Method registerHeldItemLook = api.getMethod("heldItemLook", String.class, heldItemLook);
            Method leaveHandsToMinecraft = api.getMethod("leaveHandsToMinecraft", String.class, handCondition);
            Method drawOnArm = api.getMethod("drawOnArm", String.class, armDrawHandler);
            Method compatData = api.getMethod("compatData", String.class, String.class);

            clipRequestNamed = clipRequest.getMethod("named", String.class);
            clipRequestHand = clipRequest.getMethod("hand", boolean.class);
            clipRequestProtect = clipRequest.getMethod("protect", boolean.class);
            clipRequestPriority = clipRequest.getMethod("priority", int.class);
            apiPlayClip = api.getMethod("playClip", String.class, clipRequest);

            // 0. Raider's Horn -> register compat data under BOTH item group and itemSpecific with trigger_on_input
            compatData.invoke(null, REG_ID + "_horn_compat", HORN_COMPAT_JSON);

            // 1. Netherite Gauntlet & Golden Bracer -> Punchy's vanilla EMPTY_HAND animations
            Object kindProxy = Proxy.newProxyInstance(cl, new Class<?>[]{itemKindLook}, (proxy, method, args) -> {
                if (args != null && args.length == 1 && args[0] instanceof ItemStack stack
                    && (stack.is(Gauntlets.NETHERITE_GAUNTLET) || stack.is(Bracers.GOLDEN_BRACER))) {
                    return "EMPTY_HAND";
                }
                return null;
            });
            registerItemKind.invoke(null, REG_ID + "_kind", kindProxy);

            // 2. Netherite Gauntlet & Golden Bracer -> hide flat held item so only the animated arm + worn piece renders
            Object heldProxy = Proxy.newProxyInstance(cl, new Class<?>[]{heldItemLook}, (proxy, method, args) -> {
                if (args != null && args.length == 3 && args[2] instanceof ItemStack stack
                    && (stack.is(Gauntlets.NETHERITE_GAUNTLET) || stack.is(Bracers.GOLDEN_BRACER))) {
                    return noStack;
                }
                return null;
            });
            registerHeldItemLook.invoke(null, REG_ID + "_hide_worn", heldProxy);

            // 3. Golden Bracer guarding -> temporarily yield hand to Curiosity's guard/parry animation while raising/blocking
            Object bracerGuardProxy = Proxy.newProxyInstance(cl, new Class<?>[]{handCondition}, (proxy, method, args) -> {
                if (args != null && args.length == 2 && args[0] instanceof AbstractClientPlayer player
                    && args[1] instanceof Boolean mainHand) {
                    InteractionHand hand = mainHand ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
                    if (!player.getItemInHand(hand).is(Bracers.GOLDEN_BRACER)) {
                        return false;
                    }
                    if (player.isUsingItem() && player.getUsedItemHand() == hand) {
                        return true;
                    }
                    float guard = mainHand ? BracerLayer.firstPersonMainGuard : BracerLayer.firstPersonOffGuard;
                    return guard > 0.001F;
                }
                return false;
            });
            leaveHandsToMinecraft.invoke(null, REG_ID + "_bracer_guard", bracerGuardProxy);

            // 4. Netherite Gauntlet & Golden Bracer -> draw worn models onto Punchy's animated arm
            Class<?> armDraw = Class.forName("punchy.api.PunchyApi$ArmDraw", false, cl);
            Method dPlayer = armDraw.getMethod("player");
            Method dLeftArm = armDraw.getMethod("leftArm");
            Method dLight = armDraw.getMethod("light");
            Method dPoseStack = armDraw.getMethod("poseStack");
            Method dSink = armDraw.getMethod("sink");
            Method dArmPart = armDraw.getMethod("armPart");
            Method dThroughMc = armDraw.getMethod("throughMinecraft");

            Object drawProxy = Proxy.newProxyInstance(cl, new Class<?>[]{armDrawHandler}, (proxy, method, args) -> {
                if (args != null && args.length == 1 && args[0] != null) {
                    try {
                        Object draw = args[0];
                        if (Boolean.TRUE.equals(dThroughMc.invoke(draw))) {
                            return null;
                        }
                        if (!(dPlayer.invoke(draw) instanceof AbstractClientPlayer player)) {
                            return null;
                        }
                        boolean left = Boolean.TRUE.equals(dLeftArm.invoke(draw));
                        boolean mainLeft = player.getMainArm() == HumanoidArm.LEFT;
                        ItemStack stack = (left == mainLeft) ? player.getMainHandItem() : player.getOffhandItem();
                        boolean isGauntlet = stack.is(Gauntlets.NETHERITE_GAUNTLET);
                        boolean isBracer = !isGauntlet && stack.is(Bracers.GOLDEN_BRACER);
                        if (!isGauntlet && !isBracer) {
                            return null;
                        }
                        if (!(dPoseStack.invoke(draw) instanceof PoseStack pose)
                            || !(dSink.invoke(draw) instanceof SubmitNodeCollector collector)
                            || !(dArmPart.invoke(draw) instanceof ModelPart armPart)) {
                            return null;
                        }
                        int light = (Integer) dLight.invoke(draw);
                        HumanoidArm side = left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
                        boolean armored = !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                            && !player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);

                        RENDER_STATE.skin = player.getSkin();
                        if (isGauntlet) {
                            BracerLayer.submitGauntletToArm(pose, collector, light, armPart, side, RENDER_STATE, armored);
                        } else {
                            BracerLayer.submitToArm(pose, collector, light, armPart, side, RENDER_STATE, armored, stack.hasFoil());
                        }
                    } catch (Throwable ignored) {
                    }
                }
                return null;
            });
            drawOnArm.invoke(null, REG_ID + "_worn_arm", drawProxy);
        } catch (Throwable t) {
            LoggerFactory.getLogger(VanillaIdeas.ID).warn("Could not initialize Punchy compatibility", t);
        }
    }

    public static void playHornUse(InteractionHand hand) {
        Method named = clipRequestNamed;
        Method handMethod = clipRequestHand;
        Method play = apiPlayClip;
        if (named == null || handMethod == null || play == null) {
            return;
        }
        try {
            Object req = named.invoke(null, "use_horn");
            if (req != null) {
                handMethod.invoke(req, hand == InteractionHand.MAIN_HAND);
                if (clipRequestProtect != null) {
                    clipRequestProtect.invoke(req, true);
                }
                if (clipRequestPriority != null) {
                    clipRequestPriority.invoke(req, 90);
                }
                play.invoke(null, REG_ID + "_horn", req);
            }
        } catch (Throwable ignored) {
        }
    }
}
