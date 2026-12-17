package com.mintmachine.tooltipfixes;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Works around mods whose tooltip code breaks when two threads run it for the first time at once. Minecraft builds the
 * creative-search index on a background thread the first time the creative inventory opens in a session, while the
 * screen keeps drawing tooltips for whatever is hovered, so both threads run every mod's tooltip code. If the index
 * build throws, typing in the creative search afterwards crashes the game ("charTyped event handler").
 * <ul>
 * <li>Applied Botanical Machinery 1.1.1: TooltipHandler.onTooltip fills six shared lists the first time any tooltip is
 * made, unsynchronised (ArrayIndexOutOfBoundsException).</li>
 * <li>Create: Simulated 1.3.3: BlockPropertiesTooltip.DECIMAL_FORMAT is one shared DecimalFormat. Java sets up its
 * fast or slow path on first use, and a second thread in that window gets a NullPointerException on fastPathData.
 * With Simulated's settings it settles on the slow path, which Java synchronises, so after one call it is safe.</li>
 * <li>Curios 9.6 (with Relics, or Cataclysm's belts): SlotAttribute.getOrCreate keeps one attribute per slot name in a
 * plain HashMap and creates it on first use, so two threads creating the same new name throw
 * ConcurrentModificationException. Once a name exists it only reads the map.</li>
 * <li>Accessories 1.1.0-beta.54: SlotAttribute.getAttributeHolder does the same with its own plain HashMap. With the
 * Accessories Compatibility Layer, Curios' getOrCreate is sent there too (under the Accessories slot name).</li>
 * <li>Botania Revived 2.0.4: four baubles write a UUID into their own stack the first time their attribute modifiers
 * are read, and Curios reads them for every tooltip. The creative tabs and the search index share the same stacks, so
 * two threads can write one stack at once (ArrayIndexOutOfBoundsException in PatchedDataComponentMap.set).</li>
 * </ul>
 * Each first use is done ahead of time on the main thread: at the first screen (after everything is registered and
 * before a world loads); for Curios and Accessories also the server's slot names at each world join (a dedicated
 * server sends them a moment after the join, so they're checked once a second for 30 seconds); for Botania while each
 * creative tab is built. Other mods are reached by reflection, so each part only runs when its mod is installed, and
 * a version that doesn't match only logs a warning. Was the Create: Mint &amp; Machine script tooltip_thread_fixes.js.
 */
@Mod(value = TooltipThreadFixes.MOD_ID, dist = Dist.CLIENT)
public final class TooltipThreadFixes {
    public static final String MOD_ID = "tooltip_thread_fixes";
    static final Logger LOG = LogUtils.getLogger();

    /** Every Curios slot name the Create: Mint &amp; Machine pack defines, so they exist before any world loads. */
    static final List<String> CURIOS_SLOTS = List.of("an_focus", "aviator_goggles", "back", "backpack", "bank_meter",
            "belt", "body", "bracelet", "bundle", "card", "charm", "curio", "dynamic_lantern", "elytra", "feet",
            "goggles",
            "hands", "head", "linked_typewriter", "necklace", "ring", "rings", "talisman", "tank", "waist");

    /**
     * Every Accessories slot name the Create: Mint &amp; Machine pack has: Accessories' own, the pack's, and the Curios
     * ones under the names the Accessories Compatibility Layer gives them.
     */
    static final List<String> ACCESSORIES_SLOTS = List.of("air_tank", "an_focus", "anklet", "any", "aviator_goggles",
            "back", "backpack", "bank_meter", "belt", "bundle", "cape", "card", "charm", "compass", "deep_learner",
            "dynamic_lantern", "elytra", "face", "geiger_counter", "goggles", "hand", "hat", "jetpack",
            "linked_typewriter", "map", "necklace", "ring", "rings", "shoes", "talisman", "tank", "waist", "wrist");

    static final List<String> BOTANIA_BAUBLE_CLASSES = List.of(
            "velrondevs.botania.common.item.equipment.bauble.GreatFairyRingItem",
            "velrondevs.botania.common.item.equipment.bauble.RingOfFarReachItem",
            "velrondevs.botania.common.item.equipment.bauble.TectonicGirdleItem",
            "velrondevs.botania.common.item.relic.RingOfOdinItem");
    static final List<String> BOTANIA_BAUBLE_IDS = List.of("botania:pixie_ring", "botania:reach_ring",
            "botania:knockback_belt", "botania:odin_ring");

    private boolean startupDone;
    /**
     * Curios' SlotAttribute.getOrCreate and CuriosApi.getSlots, looked up once (the server's list is read every second
     * for 30 s).
     */
    private Method slotAttributeGetOrCreate;
    private Method curiosGetSlots;
    private final Set<String> curiosNames = new HashSet<>();
    /** Accessories' SlotAttribute.getAttributeHolder and SlotTypeLoader.getSlotTypes, looked up once. */
    private Method accessoriesGetAttributeHolder;
    private Method accessoriesGetSlotTypes;
    private final Set<String> accessoriesNames = new HashSet<>();
    private int joinTicks;
    private boolean joinWarned;
    private boolean accessoriesJoinWarned;

    // Creative tabs can be built on more than one thread (the game's and JEI's), so these are shared safely
    private Botania botania;
    private boolean botaniaLooked;
    private final AtomicInteger botaniaStacks = new AtomicInteger();
    private final AtomicInteger botaniaTabs = new AtomicInteger();
    private final AtomicLong botaniaMs = new AtomicLong();
    private final AtomicBoolean botaniaWarned = new AtomicBoolean();
    /** Tab builds already checked for; only read and written on the render thread. */
    private int botaniaChecked;

    public TooltipThreadFixes(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ScreenEvent.Init.Post.class, this::onFirstScreen);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ScreenEvent.Init.Post.class,
                this::onCreativeScreen);
        if (loaded("curios") || loaded("accessories")) {
            NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, e -> {
                joinWarned = false;
                accessoriesJoinWarned = false;
                checkServerSlots();
                joinTicks = 600;
            });
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
                if (joinTicks <= 0) {
                    return;
                }
                joinTicks--;
                if (joinTicks % 20 == 0) {
                    checkServerSlots();
                }
            });
        }
        // NeoForge sends this one priority at a time across all mods, so LOWEST runs after every other mod has added
        // or moved items (a later insertAfter() naming one of the baubles would no longer find it once its data
        // changed)
        if (loaded("botania")) {
            modBus.addListener(EventPriority.LOWEST, false, BuildCreativeModeTabContentsEvent.class, this::onBuildTab);
        }
    }

    private static boolean loaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    private void onFirstScreen(ScreenEvent.Init.Post event) {
        if (startupDone) {
            return;
        }
        startupDone = true;
        fillAbmLists();
        warmSimulatedFormat();
        warmCuriosAtStartup();
        warmAccessoriesAtStartup();
    }

    // Applied Botanical Machinery ------------------------------------------------------------------------------------

    private static void fillAbmLists() {
        if (!loaded("appliedbotanicalmachinery")) {
            return;
        }
        try {
            Class<?> handler = Class.forName("appliedbotanicalmachinery.extramachinery.events.TooltipHandler");
            Field lists = handler.getField("tooltipManaAllBlocks");
            if (!((Collection<?>) lists.get(null)).isEmpty()) {
                return;
            }
            // An empty stack: the handler fills its lists, then returns without adding a line
            handler.getMethod("onTooltip", ItemTooltipEvent.class).invoke(null,
                    new ItemTooltipEvent(ItemStack.EMPTY, null, new ArrayList<>(), TooltipFlag.NORMAL,
                    Item.TooltipContext.EMPTY));
            LOG.info("[Tooltip Thread Fixes] Filled Applied Botanical Machinery's tooltip lists ({} machine blocks)",
                    ((Collection<?>) lists.get(null)).size());
        } catch (Throwable e) {
            LOG.warn("[Tooltip Thread Fixes] Could not fill Applied Botanical Machinery's tooltip lists: {}",
                    e.toString());
        }
    }

    // Create: Simulated ----------------------------------------------------------------------------------------------

    private static void warmSimulatedFormat() {
        if (!loaded("simulated")) {
            return;
        }
        try {
            Object format = Class.forName("dev.simulated_team.simulated.client.BlockPropertiesTooltip")
                    .getField("DECIMAL_FORMAT").get(null);
            String text = ((NumberFormat) format).format(1.25);
            LOG.info("[Tooltip Thread Fixes] Set up Simulated's tooltip number format (1.25 -> {})", text);
        } catch (Throwable e) {
            LOG.warn("[Tooltip Thread Fixes] Could not set up Simulated's tooltip number format: {}", e.toString());
        }
    }

    // Curios ----------------------------------------------------------------------------------------------------------

    private int createCuriosSlots(Collection<String> names) throws ReflectiveOperationException {
        if (slotAttributeGetOrCreate == null) {
            slotAttributeGetOrCreate = Class.forName("top.theillusivec4.curios.api.SlotAttribute")
                    .getMethod("getOrCreate", String.class);
        }
        Method getOrCreate = slotAttributeGetOrCreate;
        int added = 0;
        for (String name : names) {
            if (!curiosNames.add(name)) {
                continue;
            }
            getOrCreate.invoke(null, name);
            added++;
        }
        return added;
    }

    private void warmCuriosAtStartup() {
        if (!loaded("curios")) {
            return;
        }
        List<String> names = new ArrayList<>(CURIOS_SLOTS);
        if (loaded("relics")) {
            // Kept apart from the list above: if Relics can't be read, those names are still created
            try {
                RelicSlots.Found found = relicsSlotNames();
                names.addAll(found.names());
                if (found.relics() > 0 && found.withMethod() == 0) {
                    LOG.warn("[Tooltip Thread Fixes] Relics' items no longer say which slots they add (a Relics "
                            + "update?); the built-in slot list and the server's list are still used");
                }
            } catch (Throwable e) {
                LOG.warn("[Tooltip Thread Fixes] Could not read Relics' slot names; the built-in slot list and the "
                        + "server's list are still used: {}", e.toString());
            }
        }
        try {
            int added = createCuriosSlots(names);
            LOG.info("[Tooltip Thread Fixes] Created {} Curios slot attributes at startup", added);
        } catch (Throwable e) {
            LOG.warn("[Tooltip Thread Fixes] Could not create Curios slot attributes at startup: {}", e.toString());
        }
    }

    /** The slot names Relics' items add slots to ("+1 charm slot"), from each relic's slot modifiers. */
    private static RelicSlots.Found relicsSlotNames() throws ReflectiveOperationException {
        Class<?> relic = Class.forName("it.hurts.sskirillss.relics.items.relics.base.RelicItem");
        List<Item> relics = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (relic.isInstance(item)) {
                relics.add(item);
            }
        }
        return RelicSlots.names(relics, item -> new ItemStack((Item) item));
    }

    private void checkServerSlots() {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (loaded("curios")) {
            checkServerCuriosSlots(level);
        }
        if (loaded("accessories")) {
            checkServerAccessoriesSlots(level);
        }
    }

    private void checkServerCuriosSlots(Level level) {
        try {
            if (curiosGetSlots == null) {
                curiosGetSlots = Class.forName("top.theillusivec4.curios.api.CuriosApi").getMethod("getSlots",
                        Level.class);
            }
            Object slots = curiosGetSlots.invoke(null, level);
            List<String> names = new ArrayList<>();
            for (Object key : ((Map<?, ?>) slots).keySet()) {
                names.add(String.valueOf(key));
            }
            int added = createCuriosSlots(names);
            if (added > 0) {
                LOG.info("[Tooltip Thread Fixes] Created {} more Curios slot attributes from the server's list", added);
            }
        } catch (Throwable e) {
            if (!joinWarned) {
                LOG.warn("[Tooltip Thread Fixes] Could not create Curios slot attributes from the server's list: {}",
                        e.toString());
            }
            joinWarned = true;
        }
    }

    // Accessories -----------------------------------------------------------------------------------------------------

    private int createAccessoriesSlots(Collection<String> names) throws ReflectiveOperationException {
        if (accessoriesGetAttributeHolder == null) {
            accessoriesGetAttributeHolder = Class.forName("io.wispforest.accessories.api.attributes.SlotAttribute")
                    .getMethod("getAttributeHolder", String.class);
        }
        Method getAttributeHolder = accessoriesGetAttributeHolder;
        int added = 0;
        for (String name : names) {
            if (!accessoriesNames.add(name)) {
                continue;
            }
            getAttributeHolder.invoke(null, name);
            added++;
        }
        return added;
    }

    private void warmAccessoriesAtStartup() {
        if (!loaded("accessories")) {
            return;
        }
        try {
            int added = createAccessoriesSlots(ACCESSORIES_SLOTS);
            LOG.info("[Tooltip Thread Fixes] Created {} Accessories slot attributes at startup", added);
        } catch (Throwable e) {
            LOG.warn("[Tooltip Thread Fixes] Could not create Accessories slot attributes at startup: {}",
                    e.toString());
        }
    }

    private void checkServerAccessoriesSlots(Level level) {
        try {
            if (accessoriesGetSlotTypes == null) {
                accessoriesGetSlotTypes = Class.forName("io.wispforest.accessories.data.SlotTypeLoader")
                        .getMethod("getSlotTypes", Level.class);
            }
            Object slots = accessoriesGetSlotTypes.invoke(null, level);
            List<String> names = new ArrayList<>();
            for (Object key : ((Map<?, ?>) slots).keySet()) {
                names.add(String.valueOf(key));
            }
            int added = createAccessoriesSlots(names);
            if (added > 0) {
                LOG.info("[Tooltip Thread Fixes] Created {} more Accessories slot attributes from the server's list",
                        added);
            }
        } catch (Throwable e) {
            if (!accessoriesJoinWarned) {
                LOG.warn("[Tooltip Thread Fixes] Could not create Accessories slot attributes from the server's "
                        + "list: {}", e.toString());
            }
            accessoriesJoinWarned = true;
        }
    }

    // Botania ---------------------------------------------------------------------------------------------------------

    private record Botania(Class<?> baubleItem, Method getUuid, List<Class<?>> classes) {}

    private synchronized Botania botania() {
        if (botaniaLooked) {
            return botania;
        }
        botaniaLooked = true;
        try {
            Class<?> bauble = Class.forName("velrondevs.botania.common.item.equipment.bauble.BaubleItem");
            List<Class<?>> classes = new ArrayList<>();
            for (String c : BOTANIA_BAUBLE_CLASSES) {
                classes.add(Class.forName(c));
            }
            botania = new Botania(bauble, bauble.getMethod("getBaubleUUID", ItemStack.class), classes);
        } catch (Throwable e) {
            LOG.warn("[Tooltip Thread Fixes] Could not load Botania's bauble classes: {}", e.toString());
        }
        return botania;
    }

    private static int giveBaubleIds(Botania b, Iterable<ItemStack> entries) throws ReflectiveOperationException {
        int given = 0;
        for (ItemStack stack : entries) {
            Item item = stack.getItem();
            if (!b.baubleItem().isInstance(item)) {
                continue;
            }
            for (Class<?> c : b.classes()) {
                if (!c.isInstance(item)) {
                    continue;
                }
                b.getUuid().invoke(null, stack);
                given++;
                break;
            }
        }
        return given;
    }

    /**
     * Each time the creative tabs are built (first creative inventory of a session, and JEI's start-up), asks once for
     * every such stack's UUID, on the thread building the tab and before any other thread can see the stack.
     */
    private void onBuildTab(BuildCreativeModeTabContentsEvent event) {
        Botania b = botania();
        if (b == null) {
            return;
        }
        try {
            // The search tab is made from the other tabs' stacks, which already have their UUID by then
            if (event.getTab().getType() == CreativeModeTab.Type.SEARCH) {
                return;
            }
            botaniaTabs.incrementAndGet();
            long start = System.currentTimeMillis();
            // Most stacks are in both sets (the same object), so only the tab's own entries are counted
            botaniaStacks.addAndGet(giveBaubleIds(b, event.getParentEntries()));
            giveBaubleIds(b, event.getSearchEntries());
            botaniaMs.addAndGet(System.currentTimeMillis() - start);
        } catch (Throwable e) {
            if (botaniaWarned.compareAndSet(false, true)) {
                LOG.warn("[Tooltip Thread Fixes] Could not give Botania baubles their UUID in a creative tab: {}",
                        e.toString());
            }
        }
    }

    /**
     * When the creative inventory opens after the tabs were built, checks the search list for baubles still without
     * one.
     */
    private void onCreativeScreen(ScreenEvent.Init.Post event) {
        int tabs = botaniaTabs.get();
        if (tabs == botaniaChecked || !(event.getScreen() instanceof CreativeModeInventoryScreen)) {
            return;
        }
        botaniaChecked = tabs;
        try {
            Collection<ItemStack> items = CreativeModeTabs.searchTab().getDisplayItems();
            String summary = "Gave " + botaniaStacks.get() + " Botania bauble stacks their UUID across " + tabs
                    + " creative tab builds (" + botaniaMs.get() + " ms in all)";
            // The search list is a set that compares item and data, so a plain stack only matches one without a UUID
            if (!(items instanceof Set<ItemStack> set)) {
                LOG.info("[Tooltip Thread Fixes] {}; the creative search list is not a set, so it was not checked",
                        summary);
                return;
            }
            List<String> without = new ArrayList<>();
            for (String id : BOTANIA_BAUBLE_IDS) {
                ResourceLocation rl = ResourceLocation.parse(id);
                if (BuiltInRegistries.ITEM.containsKey(rl)
                        && set.contains(new ItemStack(BuiltInRegistries.ITEM.get(rl)))) {
                    without.add(id);
                }
            }
            if (!without.isEmpty()) {
                LOG.warn("[Tooltip Thread Fixes] The creative search list still has Botania baubles without a UUID: {}",
                        without);
            } else {
                LOG.info("[Tooltip Thread Fixes] {}; none left without one in the creative search list", summary);
            }
        } catch (Throwable e) {
            LOG.warn("[Tooltip Thread Fixes] Could not check the creative search list for Botania baubles: {}",
                    e.toString());
        }
    }
}
