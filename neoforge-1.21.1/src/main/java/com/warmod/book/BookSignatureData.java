package com.warmod.book;

import com.warmod.i18n.Msg;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.warmod.calendar.CalendarApi;
import com.warmod.util.RealDates;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Consumer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipProvider;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;

/**
 * Extra data stamped onto a written book when it's signed or copied, mirroring what
 * Camerapture does for pictures: who signed/copied it and when (server calendar date
 * first, real-world date in parentheses second).
 */
public record BookSignatureData(String signer, long signedTimestamp, String signedGameDate, String copiedBy, long copiedTimestamp, String copiedGameDate)
    implements TooltipProvider {

    public static final String PENDING_COPIER = "*pending*";

    private static final String[] REAL_MONTH_NAMES = {
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"
    };

    public static final Codec<BookSignatureData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("signer").forGetter(BookSignatureData::signer),
            Codec.LONG.fieldOf("signed_timestamp").forGetter(BookSignatureData::signedTimestamp),
            Codec.STRING.optionalFieldOf("signed_game_date", "").forGetter(BookSignatureData::signedGameDate),
            Codec.STRING.optionalFieldOf("copied_by", "").forGetter(BookSignatureData::copiedBy),
            Codec.LONG.optionalFieldOf("copied_timestamp", 0L).forGetter(BookSignatureData::copiedTimestamp),
            Codec.STRING.optionalFieldOf("copied_game_date", "").forGetter(BookSignatureData::copiedGameDate)
        )
        .apply(instance, BookSignatureData::new));

    public static BookSignatureData signed(String signer) {
        return new BookSignatureData(signer, RealDates.truncateToMinute(System.currentTimeMillis()), currentGameDate(), "", 0L, "");
    }

    public static BookSignatureData markCopied(BookSignatureData original) {
        return new BookSignatureData(
            original.signer(), original.signedTimestamp(), original.signedGameDate(),
            PENDING_COPIER, RealDates.truncateToMinute(System.currentTimeMillis()), currentGameDate()
        );
    }

    public static void fillPendingCopier(ItemStack stack, Player player) {
        BookSignatureData data = stack.get(BookSignatureRegistry.BOOK_SIGNATURE.get());
        if (data != null && PENDING_COPIER.equals(data.copiedBy())) {
            stack.set(
                BookSignatureRegistry.BOOK_SIGNATURE.get(),
                new BookSignatureData(data.signer(), data.signedTimestamp(), data.signedGameDate(), player.getName().getString(), data.copiedTimestamp(), data.copiedGameDate())
            );
        }
    }

    private static String currentGameDate() {
        String date = CalendarApi.currentDateString();
        return date == null ? "" : date;
    }

    private static String formatRealDate(long timestampMillis) {
        ZonedDateTime date = Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault());
        return String.format(
            Msg.raw("warmod.ui.book.1"),
            date.getDayOfMonth(), com.warmod.i18n.Msg.raw("warmod.ui.book_month." + date.getMonthValue()), date.getYear(), date.getHour(), date.getMinute()
        );
    }

    private static String combinedDate(String gameDate, long timestampMillis) {
        String real = formatRealDate(timestampMillis);
        return gameDate != null && !gameDate.isEmpty() ? gameDate + " (" + real + ")" : real;
    }

    @Override
    public void addToTooltip(TooltipContext context, Consumer<Component> textConsumer, TooltipFlag type) {
        textConsumer.accept(Component.literal(Msg.raw("warmod.ui.book.2") + combinedDate(this.signedGameDate, this.signedTimestamp)));
        if (!this.copiedBy.isEmpty()) {
            String copier = PENDING_COPIER.equals(this.copiedBy) ? "???" : this.copiedBy;
            textConsumer.accept(Component.literal(Msg.raw("warmod.ui.book.3") + copier));
            if (this.copiedTimestamp > 0L) {
                textConsumer.accept(Component.literal(Msg.raw("warmod.ui.book.4") + combinedDate(this.copiedGameDate, this.copiedTimestamp)));
            }
        }
    }
}
