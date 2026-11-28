package com.warmod.skills;

/**
 * Cómo ha acabado el intento de dar una habilidad de Epic Fight al desbloquear una casilla.
 *
 * <p>Vive aquí, y no en el paquete de compatibilidad, para poder nombrarlo sin arrastrar las clases de
 * Epic Fight cuando el mod no está instalado.
 */
public enum SkillGrant {
   /** Puesta en su hueco: se puede usar ya. */
   EQUIPPED,
   /** Aprendida, pero sin hueco libre donde ponerla: el jugador elige cuál se quita. */
   LEARNED,
   /** Epic Fight no la ha aceptado. No se cobra el punto. */
   FAILED
}
