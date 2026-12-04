package com.sigesmed.api.service.integracion;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class RxNormService {
    public record RxNormMatch(String rxcui, String nombre, String tty) { }

    private static final Map<String, String> SPANISH_TO_INN = Map.ofEntries(
            Map.entry("paracetamol", "acetaminophen"),
            Map.entry("amoxicilina", "amoxicillin"),
            Map.entry("ibuprofeno", "ibuprofen"),
            Map.entry("azitromicina", "azithromycin"),
            Map.entry("salbutamol", "albuterol"),
            Map.entry("loratadina", "loratadine"),
            Map.entry("omeprazol", "omeprazole"),
            Map.entry("cetirizina", "cetirizine"),
            Map.entry("prednisona", "prednisone"),
            Map.entry("diclofenaco", "diclofenac"),
            Map.entry("naproxeno", "naproxen"),
            Map.entry("cefalexina", "cephalexin"),
            Map.entry("clorfenamina", "chlorpheniramine"),
            Map.entry("dexametasona", "dexamethasone"),
            Map.entry("metformina", "metformin"),
            Map.entry("aspirina", "aspirin"),
            Map.entry("losartan", "losartan"),
            Map.entry("enalapril", "enalapril"),
            Map.entry("atorvastatina", "atorvastatin"),
            Map.entry("ciprofloxacino", "ciprofloxacin"),
            Map.entry("metamizol", "dipyrone")
    );

    private static final List<String> PREFERRED_TTYS = List.of("SCD", "SCDF", "IN", "PIN", "SBD");

    private final RestClient restClient;

    public RxNormService() {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(3500);
        rf.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    public List<RxNormMatch> buscar(String query) {
        if (query == null || query.trim().length() < 2) {
            return List.of();
        }
        String term = resolveSearchTerm(query.trim());
        try {
            JsonNode root = restClient.get()
                    .uri("https://rxnav.nlm.nih.gov/REST/drugs.json?name={name}", term)
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode groups = root != null ? root.path("drugGroup").path("conceptGroup") : null;
            if (groups == null || !groups.isArray()) {
                return List.of();
            }

            Map<String, List<RxNormMatch>> byTty = new LinkedHashMap<>();
            for (String tty : PREFERRED_TTYS) {
                byTty.put(tty, new ArrayList<>());
            }

            for (JsonNode group : groups) {
                String tty = group.path("tty").asText("").trim().toUpperCase(Locale.ROOT);
                if (!byTty.containsKey(tty)) {
                    continue;
                }
                JsonNode props = group.path("conceptProperties");
                if (props.isArray()) {
                    for (JsonNode p : props) {
                        String rxcui = p.path("rxcui").asText("").trim();
                        String rawName = p.path("name").asText("").trim();
                        if (!rxcui.isBlank() && isCleanSinglePresentation(rawName)) {
                            byTty.get(tty).add(new RxNormMatch(rxcui, formatDisplayName(rawName), tty));
                        }
                    }
                }
            }

            Map<String, RxNormMatch> deduplicated = new LinkedHashMap<>();
            for (String tty : PREFERRED_TTYS) {
                for (RxNormMatch match : byTty.get(tty)) {
                    String dedupKey = normalizeDedupKey(match.nombre());
                    if (!dedupKey.isBlank() && !deduplicated.containsKey(dedupKey)) {
                        deduplicated.put(dedupKey, match);
                        if (deduplicated.size() >= 8) {
                            return new ArrayList<>(deduplicated.values());
                        }
                    }
                }
            }
            return new ArrayList<>(deduplicated.values());
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String resolveSearchTerm(String raw) {
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
        String firstWord = normalized.split("\\s+")[0];
        if (SPANISH_TO_INN.containsKey(normalized)) {
            return SPANISH_TO_INN.get(normalized);
        }
        if (SPANISH_TO_INN.containsKey(firstWord)) {
            return normalized.replaceFirst("^" + firstWord, SPANISH_TO_INN.get(firstWord));
        }
        return raw;
    }

    private boolean isCleanSinglePresentation(String rawName) {
        if (rawName.isBlank() || rawName.length() > 85) {
            return false;
        }
        if (rawName.startsWith("{") || rawName.contains("}") || rawName.contains(" / ")) {
            return false;
        }
        return true;
    }

    private String formatDisplayName(String rawName) {
        String clean = rawName
                .replaceAll("\\s*\\[[^\\]]*\\]", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (clean.isEmpty()) {
            return rawName;
        }
        return Character.toUpperCase(clean.charAt(0)) + clean.substring(1);
    }

    private String normalizeDedupKey(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s*\\[[^\\]]*\\]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
