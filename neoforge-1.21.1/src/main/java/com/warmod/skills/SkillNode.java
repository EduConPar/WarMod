package com.warmod.skills;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Una habilidad del árbol, tal y como viene del JSON.
 *
 * <p>No sabe nada de Minecraft a propósito: el mismo objeto lo usan el servidor para decidir si se
 * puede desbloquear y el cliente para pintarlo, y así también se prueba sin arrancar el juego.
 *
 * @param id          id local dentro de su árbol ({@code "rodar"}).
 * @param title       nombre que se ve en la ventana.
 * @param description texto del recuadro al pasar el ratón. Puede estar vacío.
 * @param icon        id de objeto para el icono; si no existe se pinta un libro.
 * @param texture     textura de 16×16 que sustituye al objeto (las de Epic Fight para rodar y paso).
 * @param x           columna en la rejilla, igual que la {@code x} de un logro.
 * @param y           fila en la rejilla.
 * @param cost        puntos que cuesta. Las raíces no cuestan nada.
 * @param requires    basta con tener <b>una</b> de estas: así convergen las ramas que salen de una
 *                    elección (rodar o paso).
 * @param exclusive   grupo de elección: solo se puede tener una habilidad de cada grupo. Null si no
 *                    compite con nada.
 * @param shape       forma de la casilla: {@link Shape#AUTO} decide por el contenido.
 * @param stats       estadísticas que suma, por clave (ver {@link SkillStat}).
 * @param epicFightSkill habilidad de Epic Fight que se aprende al desbloquearla, o null.
 * @param root        la entrada del árbol: viene dada por la clase y no se compra.
 */
public record SkillNode(
   String id,
   String title,
   String description,
   String icon,
   String texture,
   float x,
   float y,
   int cost,
   List<String> requires,
   String exclusive,
   Frame frame,
   Shape shape,
   Map<String, Integer> stats,
   String epicFightSkill,
   boolean root
) {
   /**
    * La forma de la casilla, que separa de un vistazo lo importante de lo accesorio: <b>cuadrado</b> para las
    * habilidades —las de Epic Fight y las raíces de clase— y <b>círculo</b> para los puntos de estadística.
    *
    * <p>{@link #AUTO} lo decide por lo que hace la habilidad, que es lo normal; los otros dos valores están
    * para forzarlo desde el JSON cuando haga falta.
    */
   public enum Shape {
      AUTO,
      SQUARE,
      CIRCLE;

      static Shape parse(String raw) {
         if (raw == null || raw.isBlank()) {
            return AUTO;
         }

         try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("forma desconocida '" + raw + "' (auto, square o circle)");
         }
      }
   }

   /** El marco del icono. Son los tres de los logros y significan lo mismo: normal, hito y cumbre. */
   public enum Frame {
      TASK,
      GOAL,
      CHALLENGE;

      static Frame parse(String raw) {
         if (raw == null || raw.isBlank()) {
            return TASK;
         }

         try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("marco desconocido '" + raw + "' (task, goal o challenge)");
         }
      }
   }
}
