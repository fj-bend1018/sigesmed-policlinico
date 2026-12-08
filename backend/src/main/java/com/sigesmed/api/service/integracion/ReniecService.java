package com.sigesmed.api.service.integracion;

import java.text.Normalizer;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class ReniecService implements ProveedorDni {
    private static final Set<String> MALE_NAMES = Set.of(
            "aaron", "abel", "abraham", "adrian", "agustin", "alan", "alberto", "alejandro", "alex", "alexander",
            "alexandro", "alfonso", "alfredo", "alonso", "alvaro", "amadeo", "andres", "angel", "anibal", "anthony",
            "antonio", "ariel", "armando", "arnold", "arturo", "augusto", "axel", "benjamin", "bernardo", "borja",
            "brandon", "bryan", "bruno", "camilo", "carlos", "cesar", "christian", "claudio", "clemente", "cristian",
            "cristobal", "daniel", "danilo", "dante", "dario", "david", "diego", "edgar", "edgardo", "edson",
            "eduardo", "edward", "edwin", "elias", "eliseo", "elmer", "elvis", "emiliano", "emilio", "enrique",
            "enzo", "erick", "ernesto", "esteban", "eugenio", "ezequiel", "fabian", "fabrizio", "federico", "felipe",
            "felix", "fernando", "francisco", "franco", "frank", "freddy", "gabriel", "gael", "gerardo", "german",
            "giancarlo", "gianluca", "gonzalo", "gregorio", "guillermo", "gustavo", "hector", "henry", "hernan",
            "hugo", "humberto", "ian", "ignacio", "iker", "ismael", "israel", "ivan", "jaime", "jairo",
            "javier", "jean", "jefferson", "jeremias", "jesus", "jhon", "jhordan", "joaquin", "joel", "john",
            "jonathan", "jordan", "jorge", "jose", "joshua", "josue", "juan", "julian", "julio", "junior",
            "kevin", "leandro", "leonardo", "liam", "lorenzo", "luca", "lucas", "luciano", "luis", "manuel",
            "marcelo", "marco", "marcos", "mariano", "mario", "martin", "mateo", "matias", "mauricio", "max",
            "maximo", "michael", "miguel", "moises", "nelson", "nestor", "nicolas", "noah", "octavio", "oliver",
            "omar", "orlando", "oscar", "osvaldo", "pablo", "patricio", "paul", "pedro", "percy", "piero",
            "rafael", "ramiro", "ramon", "raul", "renato", "renzo", "ricardo", "roberto", "rodolfo", "rodrigo",
            "rogelio", "roger", "rolando", "roman", "ronald", "ronaldo", "ruben", "salvador", "samuel", "sandro",
            "santiago", "saul", "sebastian", "sergio", "simon", "steven", "tadeo", "thiago", "tobias", "tomas",
            "ulises", "valentin", "vicente", "victor", "walter", "wilfredo", "william", "williams", "wilmer", "wilson",
            "xavier", "yeremy", "yerson", "yohan", "zahir"
    );

    private static final Set<String> FEMALE_NAMES = Set.of(
            "abigail", "abril", "ada", "adela", "adriana", "agustina", "aida", "alessandra", "alexandra", "alicia",
            "alma", "amparo", "ana", "andrea", "angela", "angelica", "angie", "antonella", "araceli", "aracely",
            "ariana", "astrid", "barbara", "beatriz", "belen", "berenice", "bianca", "blanca", "brenda", "brigitte",
            "camila", "carla", "carmen", "carolina", "catalina", "cecilia", "celeste", "cinthia", "cindy", "clara",
            "claudia", "concepcion", "consuelo", "cristina", "cynthia", "daisy", "daniela", "dayana", "deborah", "diana",
            "dolores", "doris", "edith", "elena", "elisabeth", "elizabeth", "elsa", "elvia", "emilia", "emily",
            "erika", "esmeralda", "esperanza", "ester", "esther", "estrella", "eugenia", "eva", "fabiola", "fatima",
            "fernanda", "fiorella", "flor", "florencia", "francisca", "gabriela", "gema", "genesis", "georgina", "gianella",
            "giovanna", "gisela", "gladys", "gloria", "gracia", "graciela", "guadalupe", "helen", "helena", "hilda",
            "ines", "ingrid", "irene", "iris", "irma", "isabel", "isabella", "ivette", "ivonne", "jacqueline",
            "janet", "janeth", "jazmin", "jennifer", "jessica", "jimena", "johanna", "josefina", "juana", "judith",
            "julia", "juliana", "julieta", "karen", "karina", "karla", "katherine", "kathy", "katia", "katty",
            "kelly", "kiara", "laura", "leidy", "leslie", "lesly", "leticia", "lidia", "liliana", "lina",
            "linda", "liz", "lizeth", "lizet", "lorena", "lourdes", "lucero", "lucia", "luciana", "lucy",
            "luisa", "luz", "magali", "magaly", "maite", "manuela", "marcela", "margarita", "maria", "mariana",
            "maribel", "mariela", "marilu", "marina", "marisol", "maritza", "marta", "martha", "mary", "mayra",
            "melanie", "melissa", "mercedes", "micaela", "michelle", "milagros", "miriam", "monica", "myriam", "nadia",
            "nancy", "naomi", "natalia", "natalie", "nathaly", "nayeli", "nayla", "nicole", "nieves", "noelia",
            "noemi", "nora", "norma", "nuria", "olga", "paloma", "pamela", "paola", "patricia", "patty",
            "paula", "paulina", "pilar", "priscila", "raquel", "rebeca", "renata", "rocio", "romina", "rosa",
            "rosario", "roxana", "ruth", "sabrina", "salome", "samantha", "sandra", "sara", "sharon", "sheila",
            "silvia", "socorro", "sofia", "soledad", "solange", "sonia", "stefany", "stephanie", "susana", "talia",
            "tamara", "tania", "tatiana", "teresa", "thalia", "valentina", "valeria", "valerie", "vanessa", "veronica",
            "victoria", "vilma", "violeta", "virginia", "viviana", "wendy", "ximena", "xiomara", "yadira", "yamile",
            "yanina", "yasmin", "yessenia", "yolanda", "yuliana", "zulema"
    );

    private final String provider;
    private final String token;
    private final RestClient restClient;

    public ReniecService(
            @Value("${sigesmed.reniec.provider:apisperu}") String provider,
            @Value("${sigesmed.reniec.token:}") String token) {
        this.provider = provider == null ? "apisperu" : provider.trim().toLowerCase();
        this.token = token == null ? "" : token.trim();
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(4000);
        rf.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    @Override
    public boolean isConfigurado() {
        return !token.isBlank();
    }

    @Override
    public DniLookupResult consultar(String dni) {
        if (dni == null || !dni.matches("^[0-9]{8}$")) {
            throw new IllegalArgumentException("El DNI debe tener exactamente 8 dígitos numéricos.");
        }
        if (!isConfigurado()) {
            return new DniLookupResult(dni, "", "", "", "", provider, false,
                    "Consulta RENIEC no configurada (define SIGESMED_RENIEC_TOKEN en .env para habilitarla).", "");
        }
        try {
            if ("endpoint".equals(provider) || "endpoint.pe".equals(provider)) {
                JsonNode root = restClient.get()
                        .uri("https://api.endpoint.pe/v1/dni/{dni}", dni)
                        .header("Authorization", "Bearer " + token)
                        .retrieve()
                        .body(JsonNode.class);
                JsonNode data = root != null ? root.path("data") : null;
                if (data == null || data.isMissingNode() || data.path("nombres").asString("").isBlank()) {
                    return new DniLookupResult(dni, "", "", "", "", "endpoint.pe", true, "No se encontraron datos para el DNI.", "");
                }
                String nombres = data.path("nombres").asString("");
                String pat = data.path("apellido_paterno").asString("");
                String mat = data.path("apellido_materno").asString("");
                String full = data.path("nombre_completo").asString((nombres + " " + pat + " " + mat).trim());
                String genero = resolverGenero(data, nombres);
                return new DniLookupResult(dni, nombres, pat, mat, full, "endpoint.pe", true, "Consulta exitosa.", genero);
            }

            JsonNode root = restClient.get()
                    .uri("https://dniruc.apisperu.com/api/v1/dni/{dni}?token={token}", dni, token)
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || root.path("nombres").asString("").isBlank()) {
                return new DniLookupResult(dni, "", "", "", "", "apisperu", true, "No se encontraron datos para el DNI.", "");
            }
            String nombres = root.path("nombres").asString("");
            String pat = root.path("apellidoPaterno").asString("");
            String mat = root.path("apellidoMaterno").asString("");
            String full = (nombres + " " + pat + " " + mat).trim();
            String genero = resolverGenero(root, nombres);
            return new DniLookupResult(dni, nombres, pat, mat, full, "apisperu", true, "Consulta exitosa.", genero);
        } catch (Exception ex) {
            return new DniLookupResult(dni, "", "", "", "", provider, true,
                    "No se pudo consultar el proveedor RENIEC en este momento.", "");
        }
    }

    private String resolverGenero(JsonNode node, String nombres) {
        if (node != null) {
            String raw = node.path("sexo").asString("").trim();
            if (raw.isBlank()) {
                raw = node.path("genero").asString("").trim();
            }
            if (!raw.isBlank()) {
                String norm = raw.toUpperCase();
                if ("M".equals(norm) || "MASCULINO".equals(norm) || "HOMBRE".equals(norm) || "1".equals(norm)) {
                    return "MASCULINO";
                }
                if ("F".equals(norm) || "FEMENINO".equals(norm) || "MUJER".equals(norm) || "2".equals(norm)) {
                    return "FEMENINO";
                }
            }
        }
        if (nombres == null || nombres.isBlank()) {
            return "";
        }
        String first = Normalizer.normalize(nombres.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase()
                .split("\\s+")[0];
        if (first.isBlank()) return "";
        if (MALE_NAMES.contains(first)) return "MASCULINO";
        if (FEMALE_NAMES.contains(first)) return "FEMENINO";
        if (first.endsWith("a")) return "FEMENINO";
        if (first.matches(".*[ornslz]$")) return "MASCULINO";
        return "";
    }
}
