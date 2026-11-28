package com.warmod.book;

import com.warmod.WarMod;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class BookSignatureRegistry {
    /**
     * NeoForge congela los registros en cuanto termina la carga, así que no vale llamar a
     * {@code Registry.register} a mano como hacía la versión de Fabric: todo pasa por un
     * {@link DeferredRegister} enganchado al bus del mod. El precio es que las constantes dejan de
     * ser el objeto y pasan a ser un {@link Supplier}, de ahí los {@code .get()} en los usos.
     */
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
        DeferredRegister.create(BuiltInRegistries.DATA_COMPONENT_TYPE, WarMod.MOD_ID);

    private static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
        DeferredRegister.create(BuiltInRegistries.RECIPE_SERIALIZER, WarMod.MOD_ID);

    public static final Supplier<DataComponentType<BookSignatureData>> BOOK_SIGNATURE =
        COMPONENTS.register(
            "book_signature",
            () -> DataComponentType.<BookSignatureData>builder().persistent(BookSignatureData.CODEC).build()
        );

    /**
     * En 1.21.1 los serializadores de recetas especiales siguen siendo
     * {@link SimpleCraftingRecipeSerializer}, que construye la receta a partir de su categoría del
     * libro de recetas. (En 26.1 esto era un record {@code RecipeSerializer(MapCodec, StreamCodec)};
     * el cambio es justo al revés al bajar de versión.)
     */
    public static final Supplier<RecipeSerializer<BookSignatureCloningRecipe>> BOOK_SIGNATURE_CLONING =
        RECIPE_SERIALIZERS.register(
            "book_signature_cloning",
            () -> new SimpleCraftingRecipeSerializer<>(BookSignatureCloningRecipe::new)
        );

    private BookSignatureRegistry() {
    }

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        RECIPE_SERIALIZERS.register(modBus);
    }

    /** Categoría con la que se instancia la receta cuando la crea el código y no el JSON. */
    static CraftingBookCategory defaultCategory() {
        return CraftingBookCategory.MISC;
    }
}
