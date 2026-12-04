export type AvatarMode = 'initials' | 'male' | 'female' | 'neutral' | 'photo';
export type GenderChoice = 'male' | 'female' | 'neutral';

export interface UserAvatarPrefs {
  mode: AvatarMode;
  photoDataUrl?: string;
  autoDetected?: boolean;
}

const STORAGE_PREFIX = 'sigesmed_avatar_';

const MALE_NAMES = new Set([
  'aaron', 'abel', 'abraham', 'adrian', 'agustin', 'alan', 'alberto', 'alejandro', 'alex', 'alexander',
  'alexandro', 'alfonso', 'alfredo', 'alonso', 'alvaro', 'amadeo', 'andres', 'angel', 'anibal', 'anthony',
  'antonio', 'ariel', 'armando', 'arnold', 'arturo', 'augusto', 'axel', 'benjamin', 'bernardo', 'borja',
  'brandon', 'bryan', 'bruno', 'camilo', 'carlos', 'cesar', 'christian', 'claudio', 'clemente', 'cristian',
  'cristobal', 'daniel', 'danilo', 'dante', 'dario', 'david', 'diego', 'edgar', 'edgardo', 'edson',
  'eduardo', 'edward', 'edwin', 'elias', 'eliseo', 'elmer', 'elvis', 'emiliano', 'emilio', 'enrique',
  'enzo', 'erick', 'ernesto', 'esteban', 'eugenio', 'ezequiel', 'fabian', 'fabrizio', 'federico', 'felipe',
  'felix', 'fernando', 'francisco', 'franco', 'frank', 'freddy', 'gabriel', 'gael', 'gerardo', 'german',
  'giancarlo', 'gianluca', 'gonzalo', 'gregorio', 'guillermo', 'gustavo', 'hector', 'henry', 'hernan',
  'hugo', 'humberto', 'ian', 'ignacio', 'iker', 'ismael', 'israel', 'ivan', 'jaime', 'jairo',
  'javier', 'jean', 'jefferson', 'jeremias', 'jesus', 'jhon', 'jhordan', 'joaquin', 'joel', 'john',
  'jonathan', 'jordan', 'jorge', 'jose', 'joshua', 'josue', 'juan', 'julian', 'julio', 'junior',
  'kevin', 'leandro', 'leonardo', 'liam', 'lorenzo', 'luca', 'lucas', 'luciano', 'luis', 'manuel',
  'marcelo', 'marco', 'marcos', 'mariano', 'mario', 'martin', 'mateo', 'matias', 'mauricio', 'max',
  'maximo', 'michael', 'miguel', 'moises', 'nelson', 'nestor', 'nicolas', 'noah', 'octavio', 'oliver',
  'omar', 'orlando', 'oscar', 'osvaldo', 'pablo', 'patricio', 'paul', 'pedro', 'percy', 'piero',
  'rafael', 'ramiro', 'ramon', 'raul', 'renato', 'renzo', 'ricardo', 'roberto', 'rodolfo', 'rodrigo',
  'rogelio', 'roger', 'rolando', 'roman', 'ronald', 'ronaldo', 'ruben', 'salvador', 'samuel', 'sandro',
  'santiago', 'saul', 'sebastian', 'sergio', 'simon', 'steven', 'tadeo', 'thiago', 'tobias', 'tomas',
  'ulises', 'valentin', 'vicente', 'victor', 'walter', 'wilfredo', 'william', 'williams', 'wilmer', 'wilson',
  'xavier', 'yeremy', 'yerson', 'yohan', 'zahir'
]);

const FEMALE_NAMES = new Set([
  'abigail', 'abril', 'ada', 'adela', 'adriana', 'agustina', 'aida', 'alessandra', 'alexandra', 'alicia',
  'alma', 'amparo', 'ana', 'andrea', 'angela', 'angelica', 'angie', 'antonella', 'araceli', 'aracely',
  'ariana', 'astrid', 'barbara', 'beatriz', 'belen', 'berenice', 'bianca', 'blanca', 'brenda', 'brigitte',
  'camila', 'carla', 'carmen', 'carolina', 'catalina', 'cecilia', 'celeste', 'cinthia', 'cindy', 'clara',
  'claudia', 'concepcion', 'consuelo', 'cristina', 'cynthia', 'daisy', 'daniela', 'dayana', 'deborah', 'diana',
  'dolores', 'doris', 'edith', 'elena', 'elisabeth', 'elizabeth', 'elsa', 'elvia', 'emilia', 'emily',
  'erika', 'esmeralda', 'esperanza', 'ester', 'esther', 'estrella', 'eugenia', 'eva', 'fabiola', 'fatima',
  'fernanda', 'fiorella', 'flor', 'florencia', 'francisca', 'gabriela', 'gema', 'genesis', 'georgina', 'gianella',
  'giovanna', 'gisela', 'gladys', 'gloria', 'gracia', 'graciela', 'guadalupe', 'helen', 'helena', 'hilda',
  'ines', 'ingrid', 'irene', 'iris', 'irma', 'isabel', 'isabella', 'ivette', 'ivonne', 'jacqueline',
  'janet', 'janeth', 'jazmin', 'jennifer', 'jessica', 'jimena', 'johanna', 'josefina', 'juana', 'judith',
  'julia', 'juliana', 'julieta', 'karen', 'karina', 'karla', 'katherine', 'kathy', 'katia', 'katty',
  'kelly', 'kiara', 'laura', 'leidy', 'leslie', 'lesly', 'leticia', 'lidia', 'liliana', 'lina',
  'linda', 'liz', 'lizeth', 'lizet', 'lorena', 'lourdes', 'lucero', 'lucia', 'luciana', 'lucy',
  'luisa', 'luz', 'magali', 'magaly', 'maite', 'manuela', 'marcela', 'margarita', 'maria', 'mariana',
  'maribel', 'mariela', 'marilu', 'marina', 'marisol', 'maritza', 'marta', 'martha', 'mary', 'mayra',
  'melanie', 'melissa', 'mercedes', 'micaela', 'michelle', 'milagros', 'miriam', 'monica', 'myriam', 'nadia',
  'nancy', 'naomi', 'natalia', 'natalie', 'nathaly', 'nayeli', 'nayla', 'nicole', 'nieves', 'noelia',
  'noemi', 'nora', 'norma', 'nuria', 'olga', 'paloma', 'pamela', 'paola', 'patricia', 'patty',
  'paula', 'paulina', 'pilar', 'priscila', 'raquel', 'rebeca', 'renata', 'rocio', 'romina', 'rosa',
  'rosario', 'roxana', 'ruth', 'sabrina', 'salome', 'samantha', 'sandra', 'sara', 'sharon', 'sheila',
  'silvia', 'socorro', 'sofia', 'soledad', 'solange', 'sonia', 'stefany', 'stephanie', 'susana', 'talia',
  'tamara', 'tania', 'tatiana', 'teresa', 'thalia', 'valentina', 'valeria', 'valerie', 'vanessa', 'veronica',
  'victoria', 'vilma', 'violeta', 'virginia', 'viviana', 'wendy', 'ximena', 'xiomara', 'yadira', 'yamile',
  'yanina', 'yasmin', 'yessenia', 'yolanda', 'yuliana', 'zulema'
]);

export function inferGenderAvatarFromName(nombre?: string | null): GenderChoice {
  const first = (nombre ?? '')
    .trim()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .split(/\s+/)[0] ?? '';

  if (!first) return 'neutral';
  if (MALE_NAMES.has(first)) return 'male';
  if (FEMALE_NAMES.has(first)) return 'female';
  if (first.endsWith('a')) return 'female';
  if (/[ornslz]$/.test(first)) return 'male';
  return 'neutral';
}

export function genderFromReniec(genero?: string | null, nombres?: string | null): GenderChoice {
  const norm = (genero ?? '').trim().toUpperCase();
  if (norm === 'MASCULINO' || norm === 'M' || norm === 'HOMBRE') return 'male';
  if (norm === 'FEMENINO' || norm === 'F' || norm === 'MUJER') return 'female';
  return inferGenderAvatarFromName(nombres);
}

export function userInitials(
  nombre?: string | null,
  apellidoPaterno?: string | null,
  fallback = 'P'
): string {
  const first = (nombre ?? '').trim().split(/\s+/)[0]?.charAt(0) ?? '';
  const last = (apellidoPaterno ?? '').trim().split(/\s+/)[0]?.charAt(0) ?? '';
  const combined = `${first}${last}`.toUpperCase();
  return combined || (fallback.trim().charAt(0).toUpperCase() || 'P');
}

export function avatarPresetUrl(mode: 'male' | 'female' | 'neutral'): string {
  const svg = mode === 'male'
    ? `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120">
        <rect width="120" height="120" rx="60" fill="#E8F3EC"/>
        <circle cx="60" cy="45" r="20" fill="#0A4D2E"/>
        <path d="M40 42c2-14 14-20 20-20s18 6 20 20c-6-5-13-7-20-7s-14 2-20 7Z" fill="#042113"/>
        <path d="M24 108c4-22 18-32 36-32s32 10 36 32" fill="#0A4D2E"/>
        <path d="M51 76h18l-9 10z" fill="#D4AF37"/>
      </svg>`
    : mode === 'female'
      ? `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120">
          <rect width="120" height="120" rx="60" fill="#E8F3EC"/>
          <path d="M35 54c0-20 11-32 25-32s25 12 25 32v14H35V54Z" fill="#042113"/>
          <circle cx="60" cy="47" r="19" fill="#0A4D2E"/>
          <path d="M24 108c4-22 18-32 36-32s32 10 36 32" fill="#0A4D2E"/>
          <circle cx="60" cy="83" r="4" fill="#D4AF37"/>
        </svg>`
      : `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120">
          <rect width="120" height="120" rx="60" fill="#E8F3EC"/>
          <circle cx="60" cy="44" r="19" fill="#0A4D2E"/>
          <path d="M25 108c4-21 18-31 35-31s31 10 35 31" fill="#0A4D2E"/>
          <rect x="46" y="84" width="28" height="4" rx="2" fill="#D4AF37"/>
        </svg>`;
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`;
}

export function hasSavedUserAvatar(dni: string): boolean {
  if (!dni) return false;
  try {
    return Boolean(window.localStorage.getItem(`${STORAGE_PREFIX}${dni}`));
  } catch {
    return false;
  }
}

export function clearUserAvatar(dni: string): void {
  if (!dni) return;
  try {
    window.localStorage.removeItem(`${STORAGE_PREFIX}${dni}`);
  } catch {
    // Ignorar si almacenamiento local no está disponible
  }
}

export function loadUserAvatar(dni: string, nombre?: string | null): UserAvatarPrefs {
  if (dni) {
    try {
      const raw = window.localStorage.getItem(`${STORAGE_PREFIX}${dni}`);
      if (raw) {
        const parsed = JSON.parse(raw) as Partial<UserAvatarPrefs>;
        const validModes: AvatarMode[] = ['initials', 'male', 'female', 'neutral', 'photo'];
        const mode = parsed.mode && validModes.includes(parsed.mode) ? parsed.mode : 'initials';
        return { mode, photoDataUrl: parsed.photoDataUrl, autoDetected: false };
      }
    } catch {
      // Fallback a detección por nombre si falla lectura
    }
  }
  if (nombre && nombre.trim()) {
    return { mode: inferGenderAvatarFromName(nombre), autoDetected: true };
  }
  return { mode: 'initials', autoDetected: true };
}

export function saveUserAvatar(dni: string, prefs: UserAvatarPrefs): void {
  if (!dni) return;
  try {
    const clean: UserAvatarPrefs = { mode: prefs.mode, photoDataUrl: prefs.photoDataUrl };
    window.localStorage.setItem(`${STORAGE_PREFIX}${dni}`, JSON.stringify(clean));
  } catch {
    // Ignorar si almacenamiento local no está disponible
  }
}

export function resizeAvatarFile(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error('No se pudo leer la imagen.'));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error('El archivo no es una imagen válida.'));
      img.onload = () => {
        const size = 160;
        const canvas = document.createElement('canvas');
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          resolve(String(reader.result));
          return;
        }
        const minSide = Math.min(img.width, img.height);
        const sx = (img.width - minSide) / 2;
        const sy = (img.height - minSide) / 2;
        ctx.drawImage(img, sx, sy, minSide, minSide, 0, 0, size, size);
        resolve(canvas.toDataURL('image/jpeg', 0.82));
      };
      img.src = String(reader.result);
    };
    reader.readAsDataURL(file);
  });
}
