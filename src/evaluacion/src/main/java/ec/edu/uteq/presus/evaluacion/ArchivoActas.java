package ec.edu.uteq.presus.evaluacion;

import java.util.UUID;

interface ArchivoActas {
    void guardar(UUID id, byte[] pdf);
    byte[] leer(UUID id);
    void eliminar(UUID id);
}
