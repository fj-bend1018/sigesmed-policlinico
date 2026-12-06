import fs from 'node:fs';
import path from 'node:path';
import { randomUUID } from 'node:crypto';
import { execFileSync } from 'node:child_process';

function readEnvFile() {
  const env = {};
  for (const candidate of [path.resolve('.env'), path.resolve('..', '.env')]) {
    if (fs.existsSync(candidate)) {
      for (const line of fs.readFileSync(candidate, 'utf8').split(/\r?\n/)) {
        const s = line.trim();
        if (!s || s.startsWith('#') || !s.includes('=')) continue;
        const idx = s.indexOf('=');
        env[s.slice(0, idx).trim()] = s.slice(idx + 1).trim();
      }
      break;
    }
  }
  return env;
}

const dotEnv = readEnvFile();
const cfg = (k, def = '') => (process.env[k] && process.env[k].trim()) || dotEnv[k] || def;

const BASE = cfg('SIGESMED_LOAD_BASE_URL', 'http://127.0.0.1:8081/api/v1');
const SCHEMA = cfg('SIGESMED_LOAD_SCHEMA', 'sigesmed_load_test');
const DB_USER = cfg('SIGESMED_DB_USERNAME', 'postgres');
const DB_PASS = cfg('SIGESMED_DB_PASSWORD', 'postgres');
const DB_URL = cfg('SIGESMED_DB_URL', 'jdbc:postgresql://localhost:5432/sigesmed');
const DB_HOST_PORT_NAME = DB_URL.replace(/^jdbc:postgresql:\/\//, '').split('?')[0];
const [hostPort, dbName = 'sigesmed'] = DB_HOST_PORT_NAME.split('/');
const [dbHost = 'localhost', dbPort = '5432'] = hostPort.split(':');
const PSQL = cfg('SIGESMED_PSQL_PATH', 'C:\\Program Files\\PostgreSQL\\17\\bin\\psql.exe');
const ADMIN_PASS = cfg('SIGESMED_DEV_ADMIN_PASSWORD', 'admin123');
const RECEP_PASS = cfg('SIGESMED_DEV_RECEPCIONISTA_PASSWORD', 'recep123');

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[Math.max(0, idx)];
}

function summarize(times) {
  const s = [...times].sort((a, b) => a - b);
  return {
    n: s.length,
    minMs: Math.round(s[0] || 0),
    p50Ms: Math.round(percentile(s, 50)),
    p95Ms: Math.round(percentile(s, 95)),
    maxMs: Math.round(s[s.length - 1] || 0),
  };
}

class Client {
  constructor() {
    this.cookies = new Map();
  }
  absorb(res) {
    const sc = res.headers.getSetCookie ? res.headers.getSetCookie() : [];
    for (const raw of sc) {
      const pair = raw.split(';', 1)[0];
      const eq = pair.indexOf('=');
      if (eq > 0) this.cookies.set(pair.slice(0, eq).trim(), pair.slice(eq + 1).trim());
    }
  }
  cookieHeader() {
    return [...this.cookies.entries()].map(([k, v]) => `${k}=${v}`).join('; ');
  }
  async req(method, urlPath, body, extraHeaders = {}) {
    const t0 = performance.now();
    const headers = { ...extraHeaders };
    const cookie = this.cookieHeader();
    if (cookie) headers['Cookie'] = cookie;
    const xsrf = this.cookies.get('XSRF-TOKEN');
    if (xsrf && !['GET', 'HEAD', 'OPTIONS'].includes(method)) {
      headers['X-XSRF-TOKEN'] = decodeURIComponent(xsrf);
    }
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    const res = await fetch(BASE + urlPath, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    this.absorb(res);
    const ms = performance.now() - t0;
    const contentType = res.headers.get('content-type') || '';
    const buf = Buffer.from(await res.arrayBuffer());
    const data = contentType.includes('json') && buf.length ? JSON.parse(buf.toString('utf8')) : buf;
    return { status: res.status, ms, data, rawLen: buf.length };
  }
  async ensureCsrf() {
    await this.req('GET', '/csrf');
  }
  async login(identificador, clave) {
    await this.ensureCsrf();
    const res = await this.req('POST', '/auth/login', { identificador, clave });
    if (res.status !== 200) throw new Error(`Login fallo para ${identificador}: HTTP ${res.status}`);
    await this.ensureCsrf();
    return res.data;
  }
}

function runPsql(sql) {
  return execFileSync(PSQL, [
    '-h', dbHost, '-p', dbPort, '-U', DB_USER, '-d', dbName,
    '-v', 'ON_ERROR_STOP=1', '-t', '-A', '-c', sql,
  ], { env: { ...process.env, PGPASSWORD: DB_PASS }, encoding: 'utf8' }).trim();
}

async function main() {
  // 1. 50 concurrent availability queries
  const pub = new Client();
  const esps = (await pub.req('GET', '/especialidades')).data;
  const espId = esps[0].id;
  const docs = (await pub.req('GET', `/especialidades/${espId}/medicos`)).data;
  const docId = docs[0].id;
  const queryDateObj = new Date(Date.now() + 86400_000);
  if (queryDateObj.getUTCDay() === 0) queryDateObj.setUTCDate(queryDateObj.getUTCDate() + 1);
  const queryFecha = queryDateObj.toISOString().slice(0, 10);

  const availResults = await Promise.all(
    Array.from({ length: 50 }, () => pub.req('GET', `/medicos/${docId}/horarios?fecha=${queryFecha}`))
  );
  const availErrors = availResults.filter(r => r.status !== 200).length;
  const availStats = summarize(availResults.map(r => r.ms));

  // 2. 20 concurrent patients booking the exact same slot
  const admin = new Client();
  await admin.login('74829105', ADMIN_PASS);
  const targetDate = '2027-06-15';
  const targetTime = '09:00:00';
  const createdSlotRes = await admin.req('POST', '/administrador/horarios', {
    doctorId: docId, fecha: targetDate, hora: targetTime,
  });
  if (createdSlotRes.status !== 200 && createdSlotRes.status !== 201) {
    throw new Error(`No se pudo crear horario para prueba concurrencia: ${createdSlotRes.status}`);
  }
  const contestedHorarioId = createdSlotRes.data.id;

  const racePatients = [];
  for (let i = 1; i <= 20; i++) {
    const dni = `91000${String(i).padStart(3, '0')}`;
    const c = new Client();
    await c.ensureCsrf();
    const reg = await c.req('POST', '/auth/registro', {
      nombre: 'Carga',
      apellidoPaterno: `Test${i}`,
      apellidoMaterno: 'Sprint4',
      dni,
      fechaNacimiento: '1995-05-15',
      correo: `carga${i}@sigesmed.local`,
      clave: `CargaPass#${i}`,
      celular: `980000${String(i).padStart(3, '0')}`,
    });
    if (reg.status !== 201 && reg.status !== 200) throw new Error(`Registro fallo (${dni}): ${reg.status}`);
    await c.login(dni, `CargaPass#${i}`);
    racePatients.push(c);
  }

  const bookingRes = await Promise.all(
    racePatients.map(c => c.req('POST', '/citas', { horarioId: contestedHorarioId, especialidadId: espId }))
  );
  const createdCount = bookingRes.filter(r => r.status === 201 || r.status === 200).length;
  const conflictCount = bookingRes.filter(r => r.status === 409).length;
  const err5xxCount = bookingRes.filter(r => r.status >= 500).length;
  const dbActiveForSlot = Number(runPsql(
    `SELECT COUNT(*) FROM ${SCHEMA}.cita WHERE horario_id = ${contestedHorarioId} AND estado IN ('RESERVADA','CONFIRMADA')`
  ));

  // Seed 5000 appointments in isolated schema sigesmed_load_test
  runPsql(`
    SET search_path TO ${SCHEMA};
    INSERT INTO horario (doctor_id, fecha, hora, disponible, estado)
    SELECT ${docId}, DATE '2026-01-01' + ((g / 12)::int), TIME '08:00:00' + ((g % 12) * INTERVAL '1 hour'), FALSE, 'OCUPADO'
    FROM generate_series(1, 5000) AS g
    ON CONFLICT DO NOTHING;

    INSERT INTO cita (paciente_id, horario_id, especialidad_id, estado, creado_en)
    SELECT (SELECT id FROM paciente ORDER BY id LIMIT 1), h.id, ${espId},
           CASE WHEN (h.id % 5) = 0 THEN 'NO_ASISTIO' ELSE 'ATENDIDA' END,
           NOW() - ((h.id % 90) * INTERVAL '1 day')
    FROM horario h
    WHERE h.fecha >= DATE '2026-01-01' AND h.fecha < DATE '2027-04-01'
      AND NOT EXISTS (SELECT 1 FROM cita c WHERE c.horario_id = h.id)
    LIMIT 5000;
  `);
  const totalCitasInDb = Number(runPsql(`SELECT COUNT(*) FROM ${SCHEMA}.cita`));

  // 3. Measure admin resumen & Excel export across >= 5000 rows (warm + 5 iterations)
  await admin.req('GET', '/administrador/reportes/resumen');
  const resumenTimes = [];
  let resumenTotal = 0;
  for (let i = 0; i < 5; i++) {
    const r = await admin.req('GET', '/administrador/reportes/resumen');
    if (r.status !== 200) throw new Error(`Resumen fallo: ${r.status}`);
    resumenTimes.push(r.ms);
    resumenTotal = r.data.total;
  }

  await admin.req('GET', '/administrador/reportes/citas.xlsx');
  const excelTimes = [];
  let excelBytes = 0;
  let validXlsxHeader = false;
  for (let i = 0; i < 5; i++) {
    const r = await admin.req('GET', '/administrador/reportes/citas.xlsx');
    if (r.status !== 200) throw new Error(`Excel fallo: ${r.status}`);
    excelTimes.push(r.ms);
    excelBytes = r.rawLen;
    validXlsxHeader = r.data instanceof Buffer && r.data.subarray(0, 2).toString('ascii') === 'PK';
  }

  // 4. Exercise N+1-fixed list endpoints once cleanly (mark timestamps / single calls)
  const recep = new Client();
  await recep.login('48291637', RECEP_PASS);
  await admin.req('POST', '/administrador/medicamentos', {
    codigo: 'MED-LOAD-1', rxcui: '161', nombre: 'Paracetamol Carga', presentacion: 'Tab', stock: 50, precio: 1.0,
  });
  const doc = new Client();
  await doc.login('62948173', 'doc123');
  const docSlot = await admin.req('POST', '/administrador/horarios', {
    doctorId: docId, fecha: '2027-06-16', hora: '10:00:00',
  });
  const patientBooked = racePatients[0];
  const booked = await patientBooked.req('POST', '/citas', { horarioId: docSlot.data.id, especialidadId: espId });
  await doc.req('POST', '/doctor/recetas', {
    citaId: booked.data.id,
    diagnostico: 'Control carga',
    indicacionesGenerales: 'Hidratación',
    items: [
      { nombreMedicamento: 'Med A', dosis: '500mg', frecuencia: 'c/8h', duracion: '3d' },
      { nombreMedicamento: 'Med B', dosis: '100mg', frecuencia: 'c/12h', duracion: '5d' },
    ],
  });
  await patientBooked.req('POST', '/pagos/wallet/PLIN', { citaId: booked.data.id }, {
    'X-Idempotency-Key': randomUUID(),
  });

  const logFile = cfg('SIGESMED_LOAD_LOG_FILE', '');
  async function measureSql(label, fn) {
    const startOffset = logFile && fs.existsSync(logFile) ? fs.statSync(logFile).size : 0;
    const res = await fn();
    await new Promise(r => setTimeout(r, 80));
    let selects = -1;
    let updates = -1;
    if (logFile && fs.existsSync(logFile)) {
      const fd = fs.openSync(logFile, 'r');
      const endSize = fs.statSync(logFile).size;
      const len = Math.max(0, endSize - startOffset);
      const buf = Buffer.alloc(len);
      if (len > 0) fs.readSync(fd, buf, 0, len, startOffset);
      fs.closeSync(fd);
      const chunk = buf.toString('utf8');
      selects = (chunk.match(/org\.hibernate\.SQL\s*:\s*select\b/gi) || []).length;
      updates = (chunk.match(/org\.hibernate\.SQL\s*:\s*update\b/gi) || []).length;
    }
    return { label, status: res.status, selects, updates };
  }

  const sqlCounts = [
    await measureSql('paciente_citas', () => patientBooked.req('GET', '/citas/mias?vista=PROXIMAS')),
    await measureSql('paciente_recetas', () => patientBooked.req('GET', '/pacientes/recetas')),
    await measureSql('admin_transacciones', () => admin.req('GET', '/administrador/transacciones')),
    await measureSql('admin_recetas_recientes', () => admin.req('GET', '/administrador/recetas-recientes')),
    await measureSql('doctor_citas', () => doc.req('GET', '/doctor/citas')),
    await measureSql('admin_reportes_resumen', () => admin.req('GET', '/administrador/reportes/resumen')),
  ];

  const report = {
    availability50: { ...availStats, errors: availErrors },
    bookingRace20: { created: createdCount, conflict409: conflictCount, serverError5xx: err5xxCount, dbActiveForSlot },
    citasInDb: totalCitasInDb,
    resumen5k: { ...summarize(resumenTimes), totalReported: resumenTotal },
    excel5k: { ...summarize(excelTimes), bytes: excelBytes, validXlsxHeader },
    sqlCounts,
  };
  console.log('LOAD_TEST_RESULT=' + JSON.stringify(report));

  if (availErrors > 0 || createdCount !== 1 || conflictCount !== 19 || err5xxCount > 0 || dbActiveForSlot !== 1) {
    process.exitCode = 1;
  }
  if (totalCitasInDb < 5000 || !validXlsxHeader || report.resumen5k.p95Ms >= 2000 || report.excel5k.p95Ms >= 2000) {
    process.exitCode = 1;
  }
}

main().catch(err => {
  console.error(err);
  process.exit(1);
});
