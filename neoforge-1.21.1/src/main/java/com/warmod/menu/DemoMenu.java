package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.BannerData;
import com.warmod.domain.Company;
import com.warmod.domain.CompanyPermission;
import com.warmod.domain.NationPermission;
import com.warmod.domain.NationRole;
import com.warmod.domain.Organization;
import com.warmod.domain.Permission;
import com.warmod.domain.Zone;
import com.warmod.domain.ChunkKey;
import com.warmod.mail.MailAddress;
import com.warmod.mail.MailService;
import com.warmod.mail.MailThread;
import com.warmod.state.WarState;
import com.warmod.util.PlayerNames;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Los menús de ejemplo de {@code /pantalla ejemplo}: una compañía o una nación inventadas, con gente,
 * roles, cartas y nexo de mentira, para que un admin vea cómo funcionan las pantallas sin ser de
 * ninguna.
 *
 * <p>Todo vive en un {@link WarState} aparte que no se guarda, con su propio correo, así que cambiar
 * el nombre, los colores o los roles, contestar cartas o expulsar a alguien solo cambia el ejemplo. Lo
 * que saldría de él (plantar o mover el nexo, asentarse, los contratos, el correo por chat, aportar
 * material) no hace nada y lo avisa. Cada admin tiene el suyo, y volver a escribir el comando lo
 * empieza de cero.
 */
public final class DemoMenu {
   /** El ejemplo abierto de cada admin. Uno por cabeza: abrir otro tira el anterior. */
   private static final Map<UUID, Sandbox> SANDBOXES = new ConcurrentHashMap<>();
   /** La gente inventada, por su uuid. */
   private static final Map<UUID, Person> PEOPLE = new LinkedHashMap<>();
   private static final long HOUR = 3_600_000L;
   private static final long DAY = 24L * HOUR;

   private record Sandbox(WarState state, MailService mail) {
   }

   /** Alguien que no existe, con lo que enseña su ficha. El equipo va cabeza, pecho, piernas, pies y manos. */
   public record Person(UUID id, String name, String classLabel, int level, Item[] gear) {
      public ItemStack[] equipment() {
         ItemStack[] out = new ItemStack[this.gear.length];
         for (int i = 0; i < out.length; i++) {
            out[i] = new ItemStack(this.gear[i]);
         }

         return out;
      }
   }

   private static final Person ALDRIC = person("Aldric", Msg.raw("warmod.ui.demo.1"), 14,
      Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, Items.IRON_SWORD, Items.SHIELD);
   private static final Person BRENNA = person("Brenna", Msg.raw("warmod.ui.demo.2"), 9,
      Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS, Items.BOW, Items.AIR);
   private static final Person CASSIAN = person("Cassian", Msg.raw("warmod.ui.demo.3"), 11,
      Items.AIR, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS, Items.BLAZE_ROD, Items.BOOK);
   private static final Person DALIA = person("Dalia", Msg.raw("warmod.ui.demo.4"), 7,
      Items.GOLDEN_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.GOLDEN_BOOTS, Items.MACE, Items.SHIELD);
   private static final Person EDMUND = person("Edmund", Msg.raw("warmod.ui.demo.1"), 20,
      Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS, Items.DIAMOND_AXE, Items.SHIELD);
   private static final Person FREYA = person("Freya", Msg.raw("warmod.ui.demo.5"), 5,
      Items.AIR, Items.LEATHER_CHESTPLATE, Items.AIR, Items.LEATHER_BOOTS, Items.CROSSBOW, Items.AIR);
   private static final Person GARETH = person("Gareth", Msg.raw("warmod.ui.demo.1"), 17,
      Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, Items.NETHERITE_SWORD, Items.SHIELD);
   private static final Person HELENA = person("Helena", Msg.raw("warmod.ui.demo.6"), 16,
      Items.AIR, Items.CHAINMAIL_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS, Items.BLAZE_ROD, Items.AIR);
   private static final Person IVO = person("Ivo", Msg.raw("warmod.ui.demo.7"), 12,
      Items.CHAINMAIL_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.CHAINMAIL_BOOTS, Items.BOW, Items.AIR);
   private static final Person JIMENA = person("Jimena", Msg.raw("warmod.ui.demo.4"), 3,
      Items.AIR, Items.LEATHER_CHESTPLATE, Items.AIR, Items.AIR, Items.WOODEN_SWORD, Items.AIR);
   /** Los que solo escriben cartas, para que el buzón tenga más de una página. */
   private static final List<Person> LETTER_WRITERS = List.of(
      person("Kai", Msg.raw("warmod.ui.demo.7"), 4, Items.AIR, Items.AIR, Items.AIR, Items.AIR, Items.BOW, Items.AIR),
      person("Lucía", Msg.raw("warmod.ui.demo.6"), 6, Items.AIR, Items.AIR, Items.AIR, Items.AIR, Items.BOOK, Items.AIR),
      person("Mateo", Msg.raw("warmod.ui.demo.1"), 2, Items.AIR, Items.AIR, Items.AIR, Items.AIR, Items.STONE_SWORD, Items.AIR),
      person("Nora", Msg.raw("warmod.ui.demo.5"), 8, Items.AIR, Items.AIR, Items.AIR, Items.AIR, Items.CROSSBOW, Items.AIR),
      person("Óscar", Msg.raw("warmod.ui.demo.8"), 5, Items.AIR, Items.AIR, Items.AIR, Items.AIR, Items.MACE, Items.AIR),
      person("Paula", Msg.raw("warmod.ui.demo.9"), 10, Items.AIR, Items.AIR, Items.AIR, Items.AIR, Items.IRON_SWORD, Items.AIR),
      person("Quim", Msg.raw("warmod.ui.demo.3"), 1, Items.AIR, Items.AIR, Items.AIR, Items.AIR, Items.STICK, Items.AIR)
   );
   private static final String[] LETTER_TEXTS = {
      Msg.raw("warmod.ui.demo.10"),
      Msg.raw("warmod.ui.demo.11"),
      Msg.raw("warmod.ui.demo.12"),
      Msg.raw("warmod.ui.demo.13"),
      Msg.raw("warmod.ui.demo.14"),
      Msg.raw("warmod.ui.demo.15"),
      Msg.raw("warmod.ui.demo.16")
   };

   private DemoMenu() {
   }

   private static Person person(String name, String classLabel, int level, Item... gear) {
      UUID id = UUID.nameUUIDFromBytes(("warmod:ejemplo:" + name).getBytes(StandardCharsets.UTF_8));
      Person person = new Person(id, name, classLabel, level, gear);
      PEOPLE.put(id, person);
      PlayerNames.placeholder(id, name);
      return person;
   }

   /** La ficha de alguien inventado, si lo es. */
   public static Optional<Person> person(UUID id) {
      return Optional.ofNullable(PEOPLE.get(id));
   }

   /** ¿Es ese el estado de un menú de ejemplo? */
   public static boolean is(WarState state) {
      for (Sandbox sandbox : SANDBOXES.values()) {
         if (sandbox.state() == state) {
            return true;
         }
      }

      return false;
   }

   /**
    * Para lo que saldría del ejemplo: en un menú de ejemplo avisa de que no hace nada.
    *
    * @return si es un menú de ejemplo, y entonces no hay que hacerlo
    */
   public static boolean blocked(WarState state, ServerPlayer player) {
      if (!is(state)) {
         return false;
      }

      player.sendSystemMessage(Component.literal(Msg.raw("warmod.ui.demo.17")));
      player.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.MASTER, 0.6F, 1.0F);
      return true;
   }

   /** El correo con el que trabaja ese estado: el del ejemplo, o el de verdad. */
   public static MailService mail(WarState state) {
      for (Sandbox sandbox : SANDBOXES.values()) {
         if (sandbox.state() == state) {
            return sandbox.mail();
         }
      }

      return MailService.get();
   }

   /** Olvida el ejemplo de un jugador, al salir del servidor. */
   public static void forget(UUID player) {
      SANDBOXES.remove(player);
   }

   /**
    * Abre el menú de una compañía o de una nación de ejemplo.
    *
    * @param asMember si el admin entra como un miembro de rango bajo en vez de como líder, para ver los
    *                 botones que su rol no puede usar
    */
   public static Organization open(ServerPlayer player, Organization.Kind kind, boolean asMember) {
      WarState state = new WarState();
      MailService mail = MailService.sandbox(state, player.server);
      SANDBOXES.put(player.getUUID(), new Sandbox(state, mail));
      Organization org = kind == Organization.Kind.COMPANY ? company(state, mail, player, asMember) : nation(state, player, asMember);
      NationMenu.open(state, null, player, org);
      return org;
   }

   // --- la compañía ------------------------------------------------------------------------------

   private static Company company(WarState state, MailService mail, ServerPlayer player, boolean asMember) {
      long now = System.currentTimeMillis();
      UUID me = player.getUUID();
      UUID leader = asMember ? ALDRIC.id() : me;
      Company company = state.companies().create(Msg.raw("warmod.ui.demo.18"), leader, now).company();
      company.banner = new BannerData("black", List.of(
         new BannerData.Layer("rhombus", "red"), new BannerData.Layer("skull", "white"), new BannerData.Layer("border", "red")));
      company.fillColor = 0xB02E26;
      company.color = 0xF9D84A;

      NationRole captain = role(state, company, Msg.raw("warmod.ui.demo.19"), "6", Msg.raw("warmod.ui.demo.20"),
         Permission.MEMBERS_VIEW, Permission.MEMBERS_MANAGE, Permission.INVITES, CompanyPermission.MAIL.id(), CompanyPermission.NEXUS.id(),
         CompanyPermission.CONTRACTS.id(), CompanyPermission.BUILD.id(), CompanyPermission.CONTAINERS.id(), CompanyPermission.STORAGE.id());
      NationRole veteran = role(state, company, Msg.raw("warmod.ui.demo.21"), "b", Msg.raw("warmod.ui.demo.22"),
         Permission.MEMBERS_VIEW, CompanyPermission.MAIL.id(), CompanyPermission.BUILD.id(), CompanyPermission.CONTAINERS.id(),
         CompanyPermission.STORAGE.id());
      NationRole recruit = role(state, company, Msg.raw("warmod.ui.demo.23"), "8", Msg.raw("warmod.ui.demo.24"),
         Permission.MEMBERS_VIEW, CompanyPermission.BUILD.id());
      ranks(captain, veteran, company.roles().get(NationRole.MEMBER_ID), recruit);

      join(company, asMember ? null : ALDRIC, captain);
      join(company, EDMUND, captain);
      join(company, CASSIAN, veteran);
      join(company, BRENNA, null);
      join(company, DALIA, null);
      join(company, FREYA, recruit);
      if (asMember) {
         company.members.add(me);
         company.memberRoles.put(me, recruit.id);
      }

      company.nexus = new Company.Nexus(player.level().dimension().location().toString(), player.getX(), player.getY(), player.getZ(), now - 3 * DAY);
      company.moveCooldownUntil = now - DAY;

      // Otras organizaciones, para el correo y la lista de destinatarios.
      Zone north = otherNation(state, Msg.raw("warmod.ui.demo.25"), GARETH, "blue", 0x3C44AA, 0x1D1D21);
      Zone south = otherNation(state, Msg.raw("warmod.ui.demo.26"), HELENA, "lime", 0x80C71F, 0x5E7C16);
      Company crows = state.companies().create(Msg.raw("warmod.ui.demo.27"), IVO.id(), now).company();
      crows.banner = new BannerData("gray", List.of(new BannerData.Layer("flower", "black")));
      crows.fillColor = 0x474F52;

      letters(mail, company, me, player.getGameProfile().getName(), north, south, crows, now);
      return company;
   }

   /** Un rol nuevo con esos permisos. Nace debajo de todo: el puesto se lo da {@link #ranks}. */
   private static NationRole role(WarState state, Organization org, String name, String color, String description, String... permissions) {
      NationRole role = state.createRole(org, name).orElseThrow();
      role.color = color;
      role.description = description;
      role.permissions = new HashSet<>(List.of(permissions));
      return role;
   }

   /** Ordena los roles de arriba abajo, debajo del líder. */
   private static void ranks(NationRole... below) {
      for (int i = 0; i < below.length; i++) {
         below[i].rank = i + 1;
      }
   }

   /** Mete a alguien inventado, con ese rol, o con el de base si es null. */
   private static void join(Organization org, Person person, NationRole role) {
      if (person == null) {
         return;
      }

      org.members().add(person.id());
      if (role != null) {
         org.memberRoles().put(person.id(), role.id);
      }
   }

   private static Zone otherNation(WarState state, String name, Person leader, String base, int fill, int border) {
      Zone zone = state.createZone(name, "ejemplo", leader.id()).zone();
      zone.banner = new BannerData(base, List.of(new BannerData.Layer("cross", "white")));
      zone.fillColor = fill;
      zone.color = border;
      return zone;
   }

   /** Las cartas del buzón: unas pocas conversaciones de verdad y, detrás, varias sueltas. */
   private static void letters(MailService mail, Company company, UUID me, String myName, Zone north, Zone south, Company crows, long now) {
      var book = mail.book();
      MailAddress self = MailAddress.company(company.id);
      MailAddress ducado = MailAddress.nation(north.id);
      MailAddress marca = MailAddress.nation(south.id);
      MailAddress cuervo = MailAddress.company(crows.id);
      String meId = me.toString();

      // Leídas, de hace días.
      MailThread siege = book.send(marca, self, HELENA.id().toString(), HELENA.name(),
         Msg.raw("warmod.ui.demo.28"), now - 9 * DAY).orElseThrow().thread();
      book.reply(siege, self, DALIA.id().toString(), DALIA.name(), Msg.raw("warmod.ui.demo.29"), now - 8 * DAY);
      book.markSeen(siege, self.key(), now);

      for (int i = 0; i < LETTER_WRITERS.size(); i++) {
         Person writer = LETTER_WRITERS.get(i);
         MailThread thread = book.send(MailAddress.player(writer.id()), self, writer.id().toString(), writer.name(), LETTER_TEXTS[i],
            now - (7 - i) * DAY + 5 * HOUR).orElseThrow().thread();
         if (i % 3 != 0) {
            book.markSeen(thread, self.key(), now);
         }
      }

      MailThread rivals = book.send(cuervo, self, IVO.id().toString(), IVO.name(),
         Msg.raw("warmod.ui.demo.30"), now - 5 * DAY).orElseThrow().thread();
      book.reply(rivals, self, meId, myName, Msg.raw("warmod.ui.demo.31"), now - 4 * DAY);
      book.reply(rivals, cuervo, IVO.id().toString(), IVO.name(), Msg.raw("warmod.ui.demo.32"), now - 4 * DAY + 2 * HOUR);
      book.markSeen(rivals, self.key(), now);

      // Sin leer, las más nuevas.
      MailThread offer = book.send(ducado, self, GARETH.id().toString(), GARETH.name(),
         Msg.raw("warmod.ui.demo.33")
            + Msg.raw("warmod.ui.demo.34"),
         now - 3 * DAY).orElseThrow().thread();
      book.reply(offer, self, ALDRIC.id().toString(), ALDRIC.name(),
         Msg.raw("warmod.ui.demo.35"), now - 2 * DAY);
      book.reply(offer, ducado, GARETH.id().toString(), GARETH.name(),
         Msg.raw("warmod.ui.demo.36")
            + Msg.raw("warmod.ui.demo.37"), now - 20 * HOUR);
      book.send(MailAddress.player(JIMENA.id()), self, JIMENA.id().toString(), JIMENA.name(),
         Msg.raw("warmod.ui.demo.38"), now - 6 * HOUR);
   }

   // --- la nación --------------------------------------------------------------------------------

   private static Zone nation(WarState state, ServerPlayer player, boolean asMember) {
      UUID me = player.getUUID();
      UUID leader = asMember ? GARETH.id() : me;
      String world = player.level().dimension().location().toString();
      Zone zone = state.createZone(Msg.raw("warmod.ui.demo.39"), world, leader).zone();
      zone.banner = new BannerData("blue", List.of(
         new BannerData.Layer("stripe_center", "yellow"), new BannerData.Layer("circle", "yellow"), new BannerData.Layer("border", "yellow")));
      zone.fillColor = 0x3C44AA;
      zone.color = 0xF9D84A;

      // Unos chunks alrededor de donde está, repartidos en dos regiones.
      int cx = player.chunkPosition().x;
      int cz = player.chunkPosition().z;
      Set<Long> capital = new HashSet<>();
      Set<Long> farms = new HashSet<>();
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            long key = ChunkKey.pack(cx + dx, cz + dz);
            zone.chunks.add(key);
            (dz <= 0 ? capital : farms).add(key);
         }
      }

      zone.regions.put(Msg.raw("warmod.ui.demo.40"), capital);
      zone.regions.put(Msg.raw("warmod.ui.demo.41"), farms);
      zone.capitalRegion = Msg.raw("warmod.ui.demo.40");

      NationRole marshal = role(state, zone, Msg.raw("warmod.ui.demo.42"), "6", Msg.raw("warmod.ui.demo.43"),
         Permission.MEMBERS_VIEW, Permission.MEMBERS_MANAGE, Permission.INVITES, NationPermission.WARS.id(), NationPermission.MAIL.id(),
         NationPermission.CHUNKS.id(), NationPermission.REGIONS.id(), NationPermission.BUILD.id(), NationPermission.CONTAINERS.id(),
         NationPermission.PROTECTION.id(), NationPermission.COLONIES_VIEW.id(), NationPermission.GUARANTEES_VIEW.id());
      NationRole steward = role(state, zone, Msg.raw("warmod.ui.demo.44"), "e", Msg.raw("warmod.ui.demo.45"),
         Permission.MEMBERS_VIEW, NationPermission.PROTECTION.id(), NationPermission.MAIL.id(), NationPermission.BUILD.id(),
         NationPermission.CONTAINERS.id(), NationPermission.COLONIES_VIEW.id(), NationPermission.GUARANTEES_VIEW.id());
      NationRole peasant = role(state, zone, Msg.raw("warmod.ui.demo.46"), "8", Msg.raw("warmod.ui.demo.47"),
         Permission.MEMBERS_VIEW, NationPermission.BUILD.id());
      ranks(marshal, steward, zone.roles.get(NationRole.MEMBER_ID), peasant);

      join(zone, asMember ? null : GARETH, marshal);
      join(zone, HELENA, steward);
      join(zone, IVO, null);
      join(zone, JIMENA, null);
      join(zone, ALDRIC, peasant);
      if (asMember) {
         zone.members.add(me);
         zone.memberRoles.put(me, peasant.id);
      }

      // Una colonia, una nación garantizada y una compañía, para que las listas no salgan vacías.
      Zone colony = otherNation(state, Msg.raw("warmod.ui.demo.25"), EDMUND, "cyan", 0x169C9C, 0x1D1D21);
      state.forceAttach(zone, colony);
      Zone ally = otherNation(state, Msg.raw("warmod.ui.demo.26"), BRENNA, "lime", 0x80C71F, 0x5E7C16);
      state.guarantee(zone, ally, System.currentTimeMillis());
      Company crows = state.companies().create(Msg.raw("warmod.ui.demo.27"), CASSIAN.id(), System.currentTimeMillis()).company();
      crows.banner = new BannerData("gray", List.of(new BannerData.Layer("flower", "black")));
      return zone;
   }
}
