package io.github.vanillaideas.fletching;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.level.Level;

public record FletchingRecipe(Ingredient fletching, Ingredient shaft, Ingredient tip, ItemStackTemplate result)
    implements Recipe<FletchingRecipe.Input> {
    public static final MapCodec<FletchingRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Ingredient.CODEC.fieldOf("fletching").forGetter(FletchingRecipe::fletching),
        Ingredient.CODEC.fieldOf("shaft").forGetter(FletchingRecipe::shaft),
        Ingredient.CODEC.fieldOf("tip").forGetter(FletchingRecipe::tip),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(FletchingRecipe::result)
    ).apply(instance, FletchingRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, FletchingRecipe> STREAM_CODEC = StreamCodec.composite(
        Ingredient.CONTENTS_STREAM_CODEC, FletchingRecipe::fletching,
        Ingredient.CONTENTS_STREAM_CODEC, FletchingRecipe::shaft,
        Ingredient.CONTENTS_STREAM_CODEC, FletchingRecipe::tip,
        ItemStackTemplate.STREAM_CODEC, FletchingRecipe::result, FletchingRecipe::new
    );

    public Ingredient ingredient(int slot) {
        return switch (slot) {
            case 0 -> fletching;
            case 1 -> shaft;
            case 2 -> tip;
            default -> throw new IndexOutOfBoundsException(slot);
        };
    }

    @Override
    public boolean matches(Input input, Level level) {
        return fletching.test(input.fletching()) && shaft.test(input.shaft()) && tip.test(input.tip());
    }

    @Override public ItemStack assemble(Input input) { return result.create(); }
    @Override public RecipeSerializer<FletchingRecipe> getSerializer() { return Fletching.SERIALIZER; }
    @Override public RecipeType<FletchingRecipe> getType() { return Fletching.RECIPE_TYPE; }
    @Override public boolean isSpecial() { return false; }
    @Override public boolean showNotification() { return true; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.create(List.of(fletching, shaft, tip)); }
    @Override public RecipeBookCategory recipeBookCategory() { return Fletching.BOOK_CATEGORY; }

    @Override
    public List<RecipeDisplay> display() {
        var empty = SlotDisplay.Empty.INSTANCE;
        return List.of(new ShapedCraftingRecipeDisplay(
            3, 3,
            List.of(
                empty, empty, tip.display(),
                empty, shaft.display(), empty,
                fletching.display(), empty, empty
            ),
            new SlotDisplay.ItemStackSlotDisplay(result),
            new SlotDisplay.ItemSlotDisplay(Items.FLETCHING_TABLE)
        ));
    }

    public record Input(ItemStack fletching, ItemStack shaft, ItemStack tip) implements RecipeInput {
        @Override
        public ItemStack getItem(int slot) {
            return switch (slot) {
                case 0 -> fletching;
                case 1 -> shaft;
                case 2 -> tip;
                default -> throw new IndexOutOfBoundsException(slot);
            };
        }

        @Override public int size() { return 3; }
    }
}
