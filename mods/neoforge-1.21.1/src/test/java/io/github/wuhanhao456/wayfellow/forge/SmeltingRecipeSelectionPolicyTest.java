package io.github.wuhanhao456.wayfellow.forge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class SmeltingRecipeSelectionPolicyTest {
    private static final List<SmeltingRecipeSelectionPolicy.Candidate> IRON_RECIPES = List.of(
        new SmeltingRecipeSelectionPolicy.Candidate(List.of("minecraft:iron_ore")),
        new SmeltingRecipeSelectionPolicy.Candidate(List.of("minecraft:deepslate_iron_ore")),
        new SmeltingRecipeSelectionPolicy.Candidate(List.of("minecraft:raw_iron"))
    );

    @Test
    void prefersTheSafePrerequisiteInputWhenTheOutputHasSeveralRecipes() {
        assertEquals(2, SmeltingRecipeSelectionPolicy.choose(
            IRON_RECIPES,
            Set.of(),
            List.of("minecraft:raw_iron")
        ));
    }

    @Test
    void reusesAnInputAlreadyInInventoryBeforeGatheringThePreferredInput() {
        assertEquals(0, SmeltingRecipeSelectionPolicy.choose(
            IRON_RECIPES,
            Set.of("minecraft:iron_ore"),
            List.of("minecraft:raw_iron")
        ));
    }

    @Test
    void fallsBackDeterministicallyWhenNoCandidateIsPreferred() {
        assertEquals(0, SmeltingRecipeSelectionPolicy.choose(
            IRON_RECIPES,
            Set.of(),
            List.of("minecraft:raw_gold")
        ));
        assertEquals(-1, SmeltingRecipeSelectionPolicy.choose(List.of(), Set.of(), List.of()));
    }

    @Test
    void resolvesConcreteSmeltingInputFromOutputRecipeOptions() {
        assertEquals("minecraft:iron_ore", SmeltingRecipeSelectionPolicy.selectInputItemId(
            List.of("minecraft:raw_iron", "minecraft:iron_ore", "minecraft:deepslate_iron_ore"),
            Set.of("minecraft:iron_ore"),
            List.of("minecraft:raw_iron")
        ));
        assertEquals("minecraft:raw_iron", SmeltingRecipeSelectionPolicy.selectInputItemId(
            List.of("minecraft:iron_ore", "minecraft:raw_iron"),
            Set.of(),
            List.of("minecraft:raw_iron")
        ));
        assertEquals("minecraft:iron_ore", SmeltingRecipeSelectionPolicy.selectInputItemId(
            List.of("minecraft:air", "minecraft:iron_ore", "minecraft:raw_iron"),
            Set.of(),
            List.of("minecraft:gold_ore")
        ));
        assertEquals("", SmeltingRecipeSelectionPolicy.selectInputItemId(
            List.of("minecraft:air", " "),
            Set.of("minecraft:iron_ore"),
            List.of("minecraft:raw_iron")
        ));
    }
}
