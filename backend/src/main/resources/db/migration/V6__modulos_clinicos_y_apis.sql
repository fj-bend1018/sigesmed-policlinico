CREATE TABLE IF NOT EXISTS medicamento (
    id BIGSERIAL PRIMARY KEY,
    codigo VARCHAR(40) NOT NULL UNIQUE,
    rxcui VARCHAR(40),
    nombre VARCHAR(180) NOT NULL,
    presentacion VARCHAR(120) NOT NULL,
    stock INTEGER NOT NULL DEFAULT 0,
    precio NUMERIC(10, 2) NOT NULL DEFAULT 0,
    estado VARCHAR(30) NOT NULL DEFAULT 'DISPONIBLE',
    imagen_url VARCHAR(500),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS consulta_clinica (
    id BIGSERIAL PRIMARY KEY,
    cita_id BIGINT NOT NULL UNIQUE REFERENCES cita(id) ON DELETE CASCADE,
    motivo_consulta VARCHAR(300),
    notas_clinicas TEXT,
    diagnostico VARCHAR(300),
    finalizada BOOLEAN NOT NULL DEFAULT FALSE,
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS receta (
    id BIGSERIAL PRIMARY KEY,
    cita_id BIGINT NOT NULL REFERENCES cita(id) ON DELETE CASCADE,
    doctor_id BIGINT NOT NULL REFERENCES doctor(id),
    paciente_id BIGINT NOT NULL REFERENCES paciente(id),
    diagnostico VARCHAR(300),
    indicaciones_generales TEXT,
    estado VARCHAR(30) NOT NULL DEFAULT 'EMITIDA',
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS receta_item (
    id BIGSERIAL PRIMARY KEY,
    receta_id BIGINT NOT NULL REFERENCES receta(id) ON DELETE CASCADE,
    medicamento_id BIGINT REFERENCES medicamento(id),
    nombre_medicamento VARCHAR(180) NOT NULL,
    rxcui VARCHAR(40),
    dosis VARCHAR(80) NOT NULL,
    frecuencia VARCHAR(80) NOT NULL,
    duracion VARCHAR(80) NOT NULL,
    indicaciones VARCHAR(300)
);

CREATE TABLE IF NOT EXISTS familiar_paciente (
    id BIGSERIAL PRIMARY KEY,
    paciente_titular_id BIGINT NOT NULL REFERENCES paciente(id) ON DELETE CASCADE,
    dni VARCHAR(8) NOT NULL,
    nombres VARCHAR(120) NOT NULL,
    apellidos VARCHAR(120) NOT NULL,
    parentesco VARCHAR(60) NOT NULL,
    fecha_nacimiento DATE,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS pago_transaccion (
    id BIGSERIAL PRIMARY KEY,
    cita_id BIGINT NOT NULL REFERENCES cita(id) ON DELETE CASCADE,
    proveedor VARCHAR(40) NOT NULL,
    external_id VARCHAR(120) UNIQUE,
    preference_id VARCHAR(120),
    estado VARCHAR(40) NOT NULL,
    monto NUMERIC(10, 2) NOT NULL,
    detalle VARCHAR(300),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO medicamento (codigo, rxcui, nombre, presentacion, stock, precio, estado)
VALUES
    ('MED-001', '723', 'Amoxicilina 500 mg', 'Cápsula', 84, 1.20, 'DISPONIBLE'),
    ('MED-002', '161', 'Paracetamol 120 mg/5 mL', 'Jarabe 60 mL', 12, 9.50, 'STOCK_BAJO'),
    ('MED-003', '5640', 'Ibuprofeno 400 mg', 'Tableta recubierta', 150, 0.80, 'DISPONIBLE'),
    ('MED-004', '28889', 'Loratadina 10 mg', 'Tableta', 0, 0.60, 'AGOTADO'),
    ('MED-005', '435', 'Salbutamol 100 mcg', 'Inhalador 200 dosis', 18, 18.00, 'DISPONIBLE')
ON CONFLICT (codigo) DO NOTHING;
