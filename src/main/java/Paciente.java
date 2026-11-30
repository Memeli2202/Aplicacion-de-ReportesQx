/**
 * Paciente compartido por toda la clínica (tabla pacientes).
 *
 * Es la ficha "actual" del paciente. Cada Reporte guarda además su propia
 * copia de nombre, documento, edad y ARS tal como se imprimió, así que
 * corregir la ficha más adelante no cambia un reporte ya impreso.
 *
 * Inmutable: para cambiar un dato se crea otro Paciente.
 */
public final class Paciente {

    public final String id;            //pacientes.id (uuid)
    public final String nombre;
    public final String documento;     //forma guardada (sin guiones), nunca null; "" si no tiene documento
    public final String tipoDocumento; //"cedula" o "pasaporte"

    public Paciente(String id, String nombre, String documento, String tipoDocumento) {
        this.id = id;
        this.nombre = nombre == null ? "" : nombre;
        this.documento = documento == null ? "" : documento;
        this.tipoDocumento = Documento.normalizarTipo(tipoDocumento);
    }

    //así se muestra en el popup de búsqueda
    @Override
    public String toString() {
        return documento.isEmpty() ? nombre : nombre + "  -  " + Documento.paraMostrar(tipoDocumento, documento);
    }
}
