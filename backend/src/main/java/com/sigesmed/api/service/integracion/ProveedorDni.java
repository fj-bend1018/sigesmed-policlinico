package com.sigesmed.api.service.integracion;

public interface ProveedorDni {
    record DniLookupResult(
            String dni,
            String nombres,
            String apellidoPaterno,
            String apellidoMaterno,
            String nombreCompleto,
            String fuente,
            boolean configurado,
            String mensaje,
            String genero
    ) {
        public DniLookupResult(
                String dni,
                String nombres,
                String apellidoPaterno,
                String apellidoMaterno,
                String nombreCompleto,
                String fuente,
                boolean configurado,
                String mensaje
        ) {
            this(dni, nombres, apellidoPaterno, apellidoMaterno, nombreCompleto, fuente, configurado, mensaje, "");
        }
    }

    boolean isConfigurado();
    DniLookupResult consultar(String dni);
}
