package com.warmod.book;

import com.warmod.WarMod;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.core.NonNullList;
import net.minecraft.world.level.Level;

/**
 * Lets a signed written book be duplicated by placing it alongside one or more plain
 * books in any crafting grid slot, same as Camerapture's picture-cloning recipe:
 * the original book comes back as a remainder and each blank book becomes a copy
 * (marked with a pending copier that gets filled in once it's taken out, see
 * CraftingResultSlotMixin).
 */
public class BookSignatureCloningRecipe extends CustomRecipe {
    public BookSignatureCloningRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level world) {
        if (!WarMod.config.enableBookSignatures || input.ingredientCount() < 2) {
            return false;
        }

        boolean hasBlankBook = false;
        boolean hasWrittenBook = false;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (!stack.isEmpty()) {
                if (stack.has(DataComponents.WRITTEN_BOOK_CONTENT)) {
                    if (hasWrittenBook) {
                        return false;
                    }
                    hasWrittenBook = true;
                } else if (stack.is(Items.BOOK)) {
                    hasBlankBook = true;
                } else {
                    return false;
                }
            }
        }
        return hasWrittenBook && hasBlankBook;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        int blankBooks = 0;
        ItemStack original = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (!stack.isEmpty()) {
                if (stack.has(DataComponents.WRITTEN_BOOK_CONTENT)) {
                    if (!original.isEmpty()) {
                        return ItemStack.EMPTY;
                    }
                    original = stack;
                } else if (stack.is(Items.BOOK)) {
                    blankBooks++;
                } else {
                    return ItemStack.EMPTY;
                }
            }
        }

        if (original.isEmpty() || blankBooks < 1) {
            return ItemStack.EMPTY;
        }

        ItemStack copies = original.copyWithCount(blankBooks);
        WrittenBookContent content = copies.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (content != null && content.generation() < WrittenBookContent.MAX_GENERATION) {
            copies.set(
                DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(
                    content.title(), content.author(), content.generation() + 1, content.pages(), content.resolved()
                )
            );
        }

        BookSignatureData data = copies.get(BookSignatureRegistry.BOOK_SIGNATURE.get());
        if (data == null) {
            data = BookSignatureData.signed(content != null ? content.author() : "");
        }
        copies.set(BookSignatureRegistry.BOOK_SIGNATURE.get(), BookSignatureData.markCopied(data));
        return copies;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remainders = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        for (int i = 0; i < remainders.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.has(DataComponents.WRITTEN_BOOK_CONTENT)) {
                remainders.set(i, stack.copyWithCount(1));
                break;
            }
        }
        return remainders;
    }

    /** En 1.21.1 la receta tiene que decir en qué rejillas cabe; hacen falta dos huecos. */
    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<? extends CustomRecipe> getSerializer() {
        return BookSignatureRegistry.BOOK_SIGNATURE_CLONING.get();
    }
}
