package com.sigesmed.api.service.integracion;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class FeriadosService {
    public record FeriadoPeru(String fecha, String nombreLocal, String nombre, boolean fijo) { }

    private final Map<Integer, List<FeriadoPeru>> cache = new ConcurrentHashMap<>();
    private final RestClient restClient;

    public FeriadosService() {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(3500);
        rf.setReadTimeout(4500);
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    public List<FeriadoPeru> obtenerFeriados(int anio) {
        return cache.computeIfAbsent(anio, this::consultarNagerOFallback);
    }

    private List<FeriadoPeru> consultarNagerOFallback(int anio) {
        try {
            JsonNode arr = restClient.get()
                    .uri("https://date.nager.at/api/v3/PublicHolidays/{year}/PE", anio)
                    .retrieve()
                    .body(JsonNode.class);
            if (arr != null && arr.isArray() && !arr.isEmpty()) {
                List<FeriadoPeru> list = new ArrayList<>();
                for (JsonNode n : arr) {
                    list.add(new FeriadoPeru(
                            n.path("date").asText(),
                            n.path("localName").asText(),
                            n.path("name").asText(),
                            n.path("fixed").asBoolean(true)));
                }
                return List.copyOf(list);
            }
        } catch (Exception ignored) {
            // Si no hay salida a internet, se usan los feriados nacionales fijos de Perú.
        }
        return List.of(
                new FeriadoPeru(LocalDate.of(anio, 1, 1).toString(), "Año Nuevo", "New Year's Day", true),
                new FeriadoPeru(LocalDate.of(anio, 5, 1).toString(), "Día del Trabajo", "Labour Day", true),
                new FeriadoPeru(LocalDate.of(anio, 6, 7).toString(), "Batalla de Arica y Día de la Bandera", "Flag Day", true),
                new FeriadoPeru(LocalDate.of(anio, 6, 29).toString(), "San Pedro y San Pablo", "Saint Peter and Saint Paul", true),
                new FeriadoPeru(LocalDate.of(anio, 7, 23).toString(), "Día de la Fuerza Aérea del Perú", "Air Force Day", true),
                new FeriadoPeru(LocalDate.of(anio, 7, 28).toString(), "Día de la Independencia", "Independence Day", true),
                new FeriadoPeru(LocalDate.of(anio, 7, 29).toString(), "Fiestas Patrias", "Independence Day", true),
                new FeriadoPeru(LocalDate.of(anio, 8, 6).toString(), "Batalla de Junín", "Battle of Junin", true),
                new FeriadoPeru(LocalDate.of(anio, 8, 30).toString(), "Santa Rosa de Lima", "Santa Rosa de Lima", true),
                new FeriadoPeru(LocalDate.of(anio, 10, 8).toString(), "Combate de Angamos", "Battle of Angamos", true),
                new FeriadoPeru(LocalDate.of(anio, 11, 1).toString(), "Día de Todos los Santos", "All Saints' Day", true),
                new FeriadoPeru(LocalDate.of(anio, 12, 8).toString(), "Inmaculada Concepción", "Immaculate Conception", true),
                new FeriadoPeru(LocalDate.of(anio, 12, 9).toString(), "Batalla de Ayacucho", "Battle of Ayacucho", true),
                new FeriadoPeru(LocalDate.of(anio, 12, 25).toString(), "Navidad", "Christmas Day", true)
        );
    }
}
