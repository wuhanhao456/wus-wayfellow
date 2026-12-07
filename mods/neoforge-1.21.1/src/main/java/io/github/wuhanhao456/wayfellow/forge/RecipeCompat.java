package io.github.wuhanhao456.wayfellow.forge;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Minecraft 1.21 moved recipe ids from {@code Recipe#getId()} to
 * {@link RecipeHolder}. The ported task engine still works on bare recipes, so
 * this keeps an identity index from each recipe back to its holder id along
 * with per-reload output and cooking lookup indexes.
 */
public final class RecipeCompat {
    private static RecipeManager indexedManager;
    private static int indexedSize = -1;
    private static List<Recipe<?>> indexedRecipes = List.of();
    private static Map<Recipe<?>, ResourceLocation> ids = new IdentityHashMap<>();
    private static List<Recipe<?>> crafting3x3 = List.of();
    private static List<Recipe<?>> crafting2x2 = List.of();
    private static List<Recipe<?>> smeltingRecipes = List.of();
    private static List<Recipe<?>> blastingRecipes = List.of();
    private static List<Recipe<?>> smokingRecipes = List.of();
    private static Map<Recipe<?>, List<List<String>>> ingredientOptionsCache = new IdentityHashMap<>();
    private static Map<String, Optional<Recipe<?>>> cookingByInputCache = new HashMap<>();

    private static HolderLookup.Provider indexedOutputRegistries;
    private static Map<String, List<Recipe<?>>> craftingByOutput = Map.of();
    private static Map<String, List<Recipe<?>>> smeltingByOutput = Map.of();
    private static Map<String, List<Recipe<?>>> blastingByOutput = Map.of();
    private static Map<String, List<Recipe<?>>> smokingByOutput = Map.of();

    private RecipeCompat() {
    }

    private static void ensureManagerIndexed(RecipeManager manager) {
        var holders = manager.getRecipes();
        if (manager == indexedManager && holders.size() == indexedSize) return;

        List<Recipe<?>> recipes = new ArrayList<>(holders.size());
        Map<Recipe<?>, ResourceLocation> nextIds = new IdentityHashMap<>(holders.size());
        List<Recipe<?>> nextCrafting3x3 = new ArrayList<>();
        List<Recipe<?>> nextCrafting2x2 = new ArrayList<>();
        List<Recipe<?>> nextSmelting = new ArrayList<>();
        List<Recipe<?>> nextBlasting = new ArrayList<>();
        List<Recipe<?>> nextSmoking = new ArrayList<>();

        for (RecipeHolder<?> holder : holders) {
            Recipe<?> recipe = holder.value();
            recipes.add(recipe);
            nextIds.put(recipe, holder.id());
            RecipeType<?> type = recipe.getType();
            if (type == RecipeType.CRAFTING) {
                if (!recipe.isSpecial()) {
                    if (recipe.canCraftInDimensions(3, 3)) nextCrafting3x3.add(recipe);
                    if (recipe.canCraftInDimensions(2, 2)) nextCrafting2x2.add(recipe);
                }
            } else if (type == RecipeType.SMELTING) {
                nextSmelting.add(recipe);
            } else if (type == RecipeType.BLASTING) {
                nextBlasting.add(recipe);
            } else if (type == RecipeType.SMOKING) {
                nextSmoking.add(recipe);
            }
        }

        indexedManager = manager;
        indexedSize = holders.size();
        indexedRecipes = Collections.unmodifiableList(recipes);
        ids = nextIds;
        crafting3x3 = Collections.unmodifiableList(nextCrafting3x3);
        crafting2x2 = Collections.unmodifiableList(nextCrafting2x2);
        smeltingRecipes = Collections.unmodifiableList(nextSmelting);
        blastingRecipes = Collections.unmodifiableList(nextBlasting);
        smokingRecipes = Collections.unmodifiableList(nextSmoking);
        ingredientOptionsCache = new IdentityHashMap<>(Math.min(4096, recipes.size()));
        cookingByInputCache = new HashMap<>();

        indexedOutputRegistries = null;
        craftingByOutput = Map.of();
        smeltingByOutput = Map.of();
        blastingByOutput = Map.of();
        smokingByOutput = Map.of();
    }

    private static void ensureOutputsIndexed(RecipeManager manager, HolderLookup.Provider registries) {
        ensureManagerIndexed(manager);
        if (registries == null || registries == indexedOutputRegistries) return;

        Map<String, List<Recipe<?>>> nextCraftingOut = new HashMap<>();
        for (Recipe<?> recipe : crafting3x3) {
            addOutputEntry(nextCraftingOut, recipe, registries);
        }
        Map<String, List<Recipe<?>>> nextSmeltingOut = new HashMap<>();
        for (Recipe<?> recipe : smeltingRecipes) {
            addOutputEntry(nextSmeltingOut, recipe, registries);
        }
        Map<String, List<Recipe<?>>> nextBlastingOut = new HashMap<>();
        for (Recipe<?> recipe : blastingRecipes) {
            addOutputEntry(nextBlastingOut, recipe, registries);
        }
        Map<String, List<Recipe<?>>> nextSmokingOut = new HashMap<>();
        for (Recipe<?> recipe : smokingRecipes) {
            addOutputEntry(nextSmokingOut, recipe, registries);
        }

        craftingByOutput = freezeOutputMap(nextCraftingOut);
        smeltingByOutput = freezeOutputMap(nextSmeltingOut);
        blastingByOutput = freezeOutputMap(nextBlastingOut);
        smokingByOutput = freezeOutputMap(nextSmokingOut);
        indexedOutputRegistries = registries;
    }

    private static void addOutputEntry(
        Map<String, List<Recipe<?>>> target,
        Recipe<?> recipe,
        HolderLookup.Provider registries
    ) {
        try {
            ItemStack output = recipe.getResultItem(registries);
            if (output.isEmpty()) return;
            String outputId = BuiltInRegistries.ITEM.getKey(output.getItem()).toString();
            target.computeIfAbsent(outputId, ignored -> new ArrayList<>()).add(recipe);
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    private static Map<String, List<Recipe<?>>> freezeOutputMap(Map<String, List<Recipe<?>>> source) {
        Map<String, List<Recipe<?>>> frozen = new HashMap<>(source.size());
        source.forEach((key, value) -> frozen.put(key, Collections.unmodifiableList(value)));
        return frozen;
    }

    /** Every loaded recipe, including datapack and KubeJS changes, in manager order. */
    public static synchronized List<Recipe<?>> recipes(RecipeManager manager) {
        ensureManagerIndexed(manager);
        return indexedRecipes;
    }

    public static synchronized ResourceLocation id(Recipe<?> recipe) {
        ResourceLocation id = ids.get(recipe);
        return id == null ? ResourceLocation.withDefaultNamespace("unknown_recipe") : id;
    }

    public static synchronized List<Recipe<?>> craftingByOutput(
        RecipeManager manager,
        HolderLookup.Provider registries,
        String outputItemId
    ) {
        ensureOutputsIndexed(manager, registries);
        return outputItemId == null ? List.of() : craftingByOutput.getOrDefault(outputItemId, List.of());
    }

    public static synchronized List<Recipe<?>> crafting2x2Recipes(RecipeManager manager) {
        ensureManagerIndexed(manager);
        return crafting2x2;
    }

    public static synchronized List<Recipe<?>> cookingByOutput(
        RecipeManager manager,
        HolderLookup.Provider registries,
        RecipeType<?> type,
        String outputItemId
    ) {
        ensureOutputsIndexed(manager, registries);
        if (outputItemId == null || outputItemId.isBlank()) return List.of();
        if (type == RecipeType.SMELTING) return smeltingByOutput.getOrDefault(outputItemId, List.of());
        if (type == RecipeType.BLASTING) return blastingByOutput.getOrDefault(outputItemId, List.of());
        if (type == RecipeType.SMOKING) return smokingByOutput.getOrDefault(outputItemId, List.of());
        return List.of();
    }

    public static synchronized List<Recipe<?>> cookingByType(RecipeManager manager, RecipeType<?> type) {
        ensureManagerIndexed(manager);
        if (type == RecipeType.SMELTING) return smeltingRecipes;
        if (type == RecipeType.BLASTING) return blastingRecipes;
        if (type == RecipeType.SMOKING) return smokingRecipes;
        return List.of();
    }

    public static synchronized Recipe<?> findCookingByInput(
        RecipeManager manager,
        ItemStack input,
        String inputItemId
    ) {
        ensureManagerIndexed(manager);
        if (inputItemId != null && !inputItemId.isBlank()) {
            Optional<Recipe<?>> cached = cookingByInputCache.get(inputItemId);
            if (cached != null) return cached.orElse(null);
        }
        Recipe<?> matched = null;
        outer:
        for (List<Recipe<?>> bucket : List.of(smeltingRecipes, blastingRecipes, smokingRecipes)) {
            for (Recipe<?> recipe : bucket) {
                try {
                    if (recipe.getIngredients().stream().anyMatch(ingredient -> ingredient.test(input))) {
                        matched = recipe;
                        break outer;
                    }
                } catch (RuntimeException | LinkageError ignored) {
                }
            }
        }
        if (inputItemId != null && !inputItemId.isBlank()) {
            cookingByInputCache.put(inputItemId, Optional.ofNullable(matched));
        }
        return matched;
    }

    public static synchronized List<List<String>> ingredientOptions(RecipeManager manager, Recipe<?> recipe) {
        if (recipe == null) return List.of();
        ensureManagerIndexed(manager);
        List<List<String>> cached = ingredientOptionsCache.get(recipe);
        if (cached != null) return cached;
        List<List<String>> options = new ArrayList<>(recipe.getIngredients().size());
        for (Ingredient ingredient : recipe.getIngredients()) {
            try {
                options.add(Arrays.stream(ingredient.getItems())
                    .map(stack -> stack.isEmpty()
                        ? "minecraft:air"
                        : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())
                    .filter(candidateId -> !candidateId.equals("minecraft:air"))
                    .distinct()
                    .toList());
            } catch (RuntimeException | LinkageError ignored) {
                options.add(List.of());
            }
        }
        List<List<String>> frozen = Collections.unmodifiableList(options);
        ingredientOptionsCache.put(recipe, frozen);
        return frozen;
    }
}
