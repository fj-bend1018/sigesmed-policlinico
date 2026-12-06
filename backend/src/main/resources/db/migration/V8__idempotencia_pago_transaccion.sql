ALTER TABLE pago_transaccion
    ADD COLUMN idempotency_key VARCHAR(100);

CREATE UNIQUE INDEX ux_pago_transaccion_idempotency_key
    ON pago_transaccion (idempotency_key)
    WHERE idempotency_key IS NOT NULL;
