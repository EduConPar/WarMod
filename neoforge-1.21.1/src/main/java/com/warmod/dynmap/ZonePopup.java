package com.warmod.dynmap;

import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ZonePopup {
   private ZonePopup() {
   }

   public static String buildHtml(Zone zone, WarState state, Function<UUID, PlayerCard> playerResolver, Optional<String> bannerUrl) {
      StringBuilder html = new StringBuilder(1024);
      html.append("<table style=\"border-collapse:collapse\"><tr>");
      bannerUrl.ifPresent(
         url -> html.append("<td style=\"vertical-align:top;padding:2px 8px 2px 2px\">")
            .append("<img src=\"")
            .append(escape(url))
            .append("\" width=\"40\" height=\"80\" style=\"border:1px solid #777\" alt=\"\"/></td>")
      );
      html.append("<td style=\"vertical-align:top;font-family:Monocraft,monospace;padding:2px\">");
      if (zone.isAbandoned()) {
         html.append("<div style=\"font-size:11px;color:#555555\">").append(escape(Msg.raw("warmod.ui.zone_popup.1"))).append("</div>");
      } else if (zone.isColony()) {
         String capital = state.zone(zone.parentZoneId).map(z -> z.displayName).orElse(zone.parentZoneId);
         html.append("<div style=\"font-size:11px;color:#555555\">").append(escape("[" + capital + "]")).append("</div>");
      }

      html.append("<div style=\"font-size:20px;font-weight:bold;line-height:1.1\">").append(escape(zone.displayName)).append("</div>");
      state.effectiveFaction(zone)
         .ifPresent(faction -> html.append("<div style=\"font-size:15px;font-weight:bold\">").append(escape(faction.displayName)).append("</div>"));
      String guarantorNames = Stream.concat(
            state.guarantorsOf(zone.id).stream().map(z -> z.displayName), state.factionGuarantorsOf(zone.id).stream().map(f -> f.displayName)
         )
         .collect(Collectors.joining(", "));
      if (!guarantorNames.isEmpty()) {
         html.append("<div style=\"font-size:11px;color:#2a6db5;margin-top:2px\">")
            .append("\ud83d\udee1 ")
            .append(escape(Msg.raw("warmod.popup.guaranteed_by", guarantorNames)))
            .append("</div>");
      }

      html.append("<div style=\"font-size:12px;font-weight:bold;margin-top:3px\">");
      boolean first = true;

      for (UUID leader : zone.leaders) {
         if (!first) {
            html.append(", ");
         }

         first = false;
         appendPlayer(html, playerResolver.apply(leader));
      }

      html.append("</div>");

      for (UUID member : zone.members) {
         html.append("<div style=\"font-size:12px;margin-top:1px\">");
         appendPlayer(html, playerResolver.apply(member));
         html.append("</div>");
      }

      html.append("</td></tr></table>");
      return html.toString();
   }

   private static void appendPlayer(StringBuilder html, PlayerCard card) {
      card.headUrl()
         .ifPresent(
            url -> html.append("<img src=\"")
               .append(escape(url))
               .append("\" width=\"16\" height=\"16\" style=\"vertical-align:middle;margin-right:4px\" alt=\"\"/>")
         );
      html.append(escape(card.name()));
   }

   static String escape(String text) {
      return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
   }
}
