/*******************************************************************************
 * Copyright 2021, the Glitchfiend Team.
 * All rights reserved.
 ******************************************************************************/
package sereneseasons.season;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import sereneseasons.api.season.Season;
import sereneseasons.api.season.SeasonHelper;
import sereneseasons.init.ModConfig;
import sereneseasons.init.ModTags;
import sereneseasons.util.NearestBiomeColorFinder;

import java.util.Optional;

public class SeasonHooks
{
    //
    // Hooks called by ASM
    //

    public static boolean shouldSnowHook(Biome biome, LevelReader levelReader, BlockPos pos)
    {
        // Anadido del fork: si la acumulacion de nieve esta desactivada, no cuaja nunca.
        if (!ModConfig.seasons.snowAccumulation)
        {
            return false;
        }

        if ((ModConfig.seasons.generateSnowAndIce && warmEnoughToRainSeasonal(levelReader, pos)) || (!ModConfig.seasons.generateSnowAndIce && biome.warmEnoughToRain(pos)))
        {
            return false;
        }
        else
        {
            if (pos.getY() >= levelReader.getMinBuildHeight() && pos.getY() < levelReader.getMaxBuildHeight() && levelReader.getBrightness(LightLayer.BLOCK, pos) < 10)
            {
                BlockState blockstate = levelReader.getBlockState(pos);
                if (blockstate.isAir() && Blocks.SNOW.defaultBlockState().canSurvive(levelReader, pos))
                {
                    return true;
                }
            }

            return false;
        }
    }

    public static boolean shouldFreezeWarmEnoughToRainHook(Biome biome, BlockPos pos, LevelReader levelReader)
    {
        // Anadido del fork: con la formacion de hielo desactivada se responde siempre "demasiado
        // calor para congelar", que es como vanilla evita poner hielo.
        if (!ModConfig.seasons.iceFormation)
        {
            return true;
        }

        return (ModConfig.seasons.generateSnowAndIce && warmEnoughToRainSeasonal(levelReader, pos)) || (!ModConfig.seasons.generateSnowAndIce && biome.warmEnoughToRain(pos));
    }

    public static boolean isRainingAtHook(Level level, BlockPos position)
    {
        if (!level.isRaining()) return false;
        else if (!level.canSeeSky(position)) return false;
        else if (level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, position).getY() > position.getY()) return false;
        else
        {
            Holder<Biome> biome = level.getBiome(position);
            Holder<Biome> effective = effectivePrecipitationBiome(level, biome, position);

            if (ModConfig.seasons.isDimensionWhitelisted(level.dimension()) && !effective.is(ModTags.Biomes.BLACKLISTED_BIOMES))
            {
                return getPrecipitationAtSeasonal(level, effective, position) == Biome.Precipitation.RAIN && warmEnoughToRainSeasonal(level, effective, position);
            }
            else
            {
                return biome.value().getPrecipitationAt(position) == Biome.Precipitation.RAIN && biome.value().getTemperature(position) >= 0.15F;
            }
        }
    }

    //
    // Hooks for different calls to getPrecipitationAt in Biome
    //

    public static Biome.Precipitation getPrecipitationAtTickIceAndSnowHook(LevelReader level, Biome biome, BlockPos pos)
    {
        Holder<Biome> effective = effectivePrecipitationBiome(level, level.getBiome(pos), pos);

        if (!effective.value().hasPrecipitation())
        {
            return Biome.Precipitation.NONE;
        }
        else
        {
            boolean shouldSnow = (ModConfig.seasons.generateSnowAndIce && coldEnoughToSnowSeasonal(level, effective, pos)) || (!ModConfig.seasons.generateSnowAndIce && effective.value().coldEnoughToSnow(pos));
            return shouldSnow ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN;
        }
    }

    //
    // General utilities
    //
    public static boolean coldEnoughToSnowSeasonal(LevelReader level, BlockPos pos)
    {
        return coldEnoughToSnowSeasonal(level, level.getBiome(pos), pos);
    }

    public static boolean coldEnoughToSnowSeasonal(LevelReader level, Holder<Biome> biome, BlockPos pos)
    {
        return !warmEnoughToRainSeasonal(level, biome, pos);
    }

    public static boolean warmEnoughToRainSeasonal(LevelReader level, BlockPos pos)
    {
        return warmEnoughToRainSeasonal(level, level.getBiome(pos), pos);
    }

    public static boolean warmEnoughToRainSeasonal(LevelReader level, Holder<Biome> biome, BlockPos pos)
    {
        return getBiomeTemperature(level, biome, pos) >= 0.15F;
    }

    public static float getBiomeTemperature(LevelReader level, Holder<Biome> biome, BlockPos pos)
    {
        if (!(level instanceof Level))
        {
            return biome.value().getTemperature(pos);
        }

        return getBiomeTemperature((Level)level, biome, pos);
    }

    public static float getBiomeTemperature(Level level, Holder<Biome> biome, BlockPos pos)
    {
        if (!ModConfig.seasons.isDimensionWhitelisted(level.dimension()) || biome.is(ModTags.Biomes.BLACKLISTED_BIOMES))
        {
            return biome.value().getTemperature(pos);
        }

        return getBiomeTemperatureInSeason(new SeasonTime(SeasonHelper.getSeasonState(level).getSeasonCycleTicks()).getSubSeason(), biome, pos);
    }

    public static float getBiomeTemperatureInSeason(Season.SubSeason subSeason, Holder<Biome> biome, BlockPos pos)
    {
        boolean tropicalBiome = biome.is(ModTags.Biomes.TROPICAL_BIOMES);
        float biomeTemp = biome.value().getTemperature(pos);
        if (!tropicalBiome && biome.value().getBaseTemperature() <= 0.8F && !biome.is(ModTags.Biomes.BLACKLISTED_BIOMES))
        {
            biomeTemp = Mth.clamp(biomeTemp + ModConfig.seasons.getSeasonProperties(subSeason).biomeTempAdjustment(), -0.5F, 2.0F);
        }

        return biomeTemp;
    }

    public static Optional<Boolean> precipitationOverrideSeasonal(Level level, Holder<Biome> biome)
    {
        if (biome.is(ModTags.Biomes.TROPICAL_BIOMES))
        {
            Season.TropicalSeason tropicalSeason = SeasonHelper.getSeasonState(level).getTropicalSeason();

            switch (tropicalSeason)
            {
                case MID_DRY:
                    return Optional.of(false);

                case MID_WET:
                    return Optional.of(true);

                default:
                    break;
            }
        }
        return Optional.empty();
    }

    public static boolean hasPrecipitationSeasonal(Level level, Holder<Biome> biome)
    {
        Optional<Boolean> override = precipitationOverrideSeasonal(level, biome);
        return override.orElseGet(() -> biome.value().hasPrecipitation());
    }

    public static Biome.Precipitation getPrecipitationAtSeasonal(Level level, Holder<Biome> biome, BlockPos pos)
    {
        if (!hasPrecipitationSeasonal(level, biome))
        {
            return Biome.Precipitation.NONE;
        }
        else
        {
            return coldEnoughToSnowSeasonal(level, biome, pos) ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN;
        }
    }

    /**
     * Anadido del fork: en playas, rios y oceanos el clima se toma del bioma de tierra mas cercano,
     * para que la costa no tenga un clima distinto del terreno que tiene pegado.
     */
    public static Holder<Biome> effectivePrecipitationBiome(LevelReader level, Holder<Biome> biome, BlockPos pos)
    {
        if (ModConfig.seasons.nearestBiomePrecipitation && biome.is(ModTags.Biomes.NEAREST_COLOR_BIOMES))
        {
            Holder<Biome> nearest = NearestBiomeColorFinder.find(level, pos.getX(), pos.getZ());

            if (nearest != null)
            {
                return nearest;
            }
        }

        return biome;
    }
}
