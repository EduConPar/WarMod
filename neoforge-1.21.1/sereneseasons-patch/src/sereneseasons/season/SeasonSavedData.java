package sereneseasons.season;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Igual que el de Serene Seasons, más los dos campos del fork: el contador de ciclos completos y la
 * marca de que el ciclo ya se enganchó al día del mundo.
 *
 * <p>En 1.21.1 los SavedData todavía se guardan a mano en NBT: no existe el
 * {@code SavedDataType(id, factory, codec, dataFixType)} de 26.1, así que en vez de un Codec van
 * {@code save} y el {@code load} estático, y el identificador es un String, no un ResourceLocation.
 */
public class SeasonSavedData extends SavedData
{
    public static final String DATA_IDENTIFIER = "seasons";
    public static final int VERSION = 0;

    public int seasonCycleTicks;
    /** Ciclos anuales completos desde que empezó el mundo. De aquí sale el año del calendario. */
    public int completedCycles;
    /** Si el ciclo ya se sincronizó con el dayTime del mundo (solo pasa una vez). */
    public boolean dayTimeSynced;

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider provider)
    {
        nbt.putInt("SeasonCycleTicks", this.seasonCycleTicks);
        nbt.putInt("CompletedCycles", this.completedCycles);
        nbt.putBoolean("DayTimeSynced", this.dayTimeSynced);
        return nbt;
    }

    public static SeasonSavedData load(CompoundTag nbt, HolderLookup.Provider provider)
    {
        SeasonSavedData data = new SeasonSavedData();
        data.seasonCycleTicks = Mth.clamp(nbt.getInt("SeasonCycleTicks"), 0, SeasonTime.ZERO.getCycleDuration());
        data.completedCycles = nbt.getInt("CompletedCycles");
        data.dayTimeSynced = nbt.getBoolean("DayTimeSynced");
        return data;
    }
}
