package com.tamagochi.tamagochi.service.retouch;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageFetcher;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import com.tamagochi.tamagochi.service.storage.PetImageUrls;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
@ConditionalOnProperty(name = "tamagotchi.retouch.enabled", havingValue = "true")
@Slf4j
public class RetouchService {

    static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final TypeReference<Map<String, StageState>> STATES = new TypeReference<>() {};

    public record Change(Integer x, Integer y, String color) {}

    record StageState(String base, String key, long at, List<Change> changes) {}

    private final TamagotchiRepository repository;
    private final PetImageStore store;
    private final PetImageFetcher fetcher;
    private final Clock clock;
    private final int maxCells;
    private final long minIntervalMs;

    public RetouchService(TamagotchiRepository repository, PetImageStore store, PetImageFetcher fetcher, Clock clock,
                          @Value("${tamagotchi.retouch.max-cells:40}") int maxCells,
                          @Value("${tamagotchi.retouch.min-interval-seconds:5}") int minIntervalSeconds) {
        this.repository = repository;
        this.store = store;
        this.fetcher = fetcher;
        this.clock = clock;
        this.maxCells = maxCells;
        this.minIntervalMs = minIntervalSeconds * 1000L;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> view(User user, String rawStage) {
        String stage = stage(rawStage);
        Tamagotchi pet = pet(user);
        String current = pet.stageImageKey(stage);
        if (!store.enabled() || current == null) return closed(stage, "NO_IMAGE", current);
        StageState st = valid(states(pet).get(stage), current);
        String base = st != null ? st.base() : current;
        byte[] original = fetcher.fetch(base);
        if (original == null) return closed(stage, "IMAGE_UNAVAILABLE", current);
        RetouchGrid.Grid grid = RetouchGrid.read(original);
        if (grid == null) return closed(stage, "NOT_PIXEL_GRID", current);
        return open(stage, grid, st, base, current);
    }

    @Transactional
    public Map<String, Object> save(User user, String rawStage, List<Change> changes) {
        String stage = stage(rawStage);
        Tamagotchi pet = pet(user);
        String current = pet.stageImageKey(stage);
        if (!store.enabled() || current == null) throw new CodedException("RETOUCH_NO_IMAGE", "이 모습의 그림이 서버에 없어요.");
        Map<String, StageState> states = states(pet);
        StageState prev = states.get(stage);
        long now = clock.millis();
        if (prev != null && now - prev.at() < minIntervalMs) {
            throw new CodedException("RETOUCH_TOO_SOON", "조금 뒤에 다시 저장해 주세요.");
        }
        StageState st = valid(prev, current);
        String base = st != null ? st.base() : current;
        byte[] original = fetcher.fetch(base);
        if (original == null) throw new CodedException("RETOUCH_IMAGE_UNAVAILABLE", "그림을 불러오지 못했어요. 잠시 뒤 다시 해 주세요.");
        RetouchGrid.Grid grid = RetouchGrid.read(original);
        if (grid == null) throw new CodedException("RETOUCH_NOT_GRID", "이 그림은 칸으로 고칠 수 없어요.");
        TreeMap<Integer, Integer> effective = check(grid, changes);

        byte[] image;
        String key;
        if (effective.isEmpty()) {
            image = original;
            key = base;
        } else {
            image = RetouchGrid.paint(original, effective);
            key = store.put(pet.getPublicId(), stage, new PetImage(image, "image/png", "png"));
        }
        if (!key.equals(current)) pet.saveStageImageKey(stage, key);
        List<Change> kept = new ArrayList<>();
        effective.forEach((i, c) -> kept.add(new Change(i % RetouchGrid.GRID, i / RetouchGrid.GRID, RetouchGrid.hex(c))));
        StageState saved = new StageState(base, key, now, kept);
        states.put(stage, saved);
        pet.saveRetouchJson(write(states));
        log.info("끄적이 그림 보강 - user={}, pet={}, stage={}, 바뀐 칸={}, key={}", user.getId(), pet.getPublicId(), stage, kept.size(), key);

        Map<String, Object> out = open(stage, grid, saved, base, key);
        out.put("imageBase64", "data:image/png;base64," + Base64.getEncoder().encodeToString(image));
        out.put("pet", TamagotchiResponse.from(pet));
        return out;
    }

    @Transactional
    public Map<String, Object> revert(User user, String rawStage) {
        return save(user, rawStage, List.of());
    }

    TreeMap<Integer, Integer> check(RetouchGrid.Grid grid, List<Change> changes) {
        int g = RetouchGrid.GRID;
        if (changes == null) changes = List.of();
        if (changes.size() > g * g) throw new CodedException("RETOUCH_TOO_MANY", "한 번에 고칠 수 있는 칸은 " + maxCells + "칸까지예요.");
        Set<Integer> palette = new HashSet<>(grid.palette());
        Set<Integer> seen = new HashSet<>();
        TreeMap<Integer, Integer> effective = new TreeMap<>();
        for (Change c : changes) {
            if (c == null || c.x() == null || c.y() == null || c.x() < 0 || c.y() < 0 || c.x() >= g || c.y() >= g) {
                throw new CodedException("RETOUCH_OUTSIDE", "그림 밖의 칸은 고칠 수 없어요.");
            }
            int i = c.y() * g + c.x();
            if (!seen.add(i)) throw new CodedException("RETOUCH_DUPLICATE", "같은 칸이 두 번 들어 있어요.");
            Integer color = RetouchGrid.parseColor(c.color());
            if (color == null || (color != RetouchGrid.CLEAR && !palette.contains(color))) {
                throw new CodedException("RETOUCH_BAD_COLOR", "이 그림에 쓰인 색만 쓸 수 있어요.");
            }
            if (color == grid.cells()[i]) continue;
            if (!grid.allowed()[i]) throw new CodedException("RETOUCH_OUTSIDE", "그림 바깥에는 새로 그릴 수 없어요.");
            effective.put(i, color);
        }
        if (effective.size() > maxCells) throw new CodedException("RETOUCH_TOO_MANY", "한 번에 고칠 수 있는 칸은 " + maxCells + "칸까지예요.");
        return effective;
    }

    private Map<String, Object> open(String stage, RetouchGrid.Grid grid, StageState st, String base, String current) {
        int[] cells = new int[grid.cells().length];
        for (int i = 0; i < cells.length; i++) cells[i] = grid.paletteIndex(grid.cells()[i]);
        StringBuilder allowed = new StringBuilder(cells.length);
        for (boolean a : grid.allowed()) allowed.append(a ? '1' : '0');
        List<Change> changes = st != null && current.equals(st.key()) && st.changes() != null ? st.changes() : List.of();
        Map<String, Object> m = base(stage, true, null, current);
        m.put("grid", RetouchGrid.GRID);
        m.put("width", grid.width());
        m.put("height", grid.height());
        m.put("palette", grid.palette().stream().map(RetouchGrid::hex).toList());
        m.put("cells", cells);
        m.put("allowed", allowed.toString());
        m.put("changes", changes);
        m.put("retouched", !changes.isEmpty() && !current.equals(base));
        m.put("originalImageUrl", PetImageUrls.of(base));
        return m;
    }

    private Map<String, Object> closed(String stage, String reason, String current) {
        Map<String, Object> m = base(stage, false, reason, current);
        m.put("changes", List.of());
        m.put("retouched", false);
        return m;
    }

    private Map<String, Object> base(String stage, boolean editable, String reason, String current) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stage", stage);
        m.put("editable", editable);
        m.put("reason", reason);
        m.put("maxChanges", maxCells);
        m.put("minIntervalSeconds", minIntervalMs / 1000);
        m.put("imageUrl", PetImageUrls.of(current));
        return m;
    }

    private static String stage(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!s.equals("baby") && !s.equals("child") && !s.equals("adult")) {
            throw new CodedException("RETOUCH_BAD_STAGE", "알 수 없는 모습이에요.");
        }
        return s;
    }

    private Tamagotchi pet(User user) {
        return repository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new CodedException("RETOUCH_NO_PET", "키우는 끄적이가 없어요."));
    }

    private static StageState valid(StageState st, String current) {
        return st != null && st.base() != null && current.equals(st.key()) ? st : null;
    }

    static Map<String, StageState> states(Tamagotchi pet) {
        String json = pet.getRetouchJson();
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try {
            Map<String, StageState> m = JSON.readValue(json, STATES);
            return m == null ? new LinkedHashMap<>() : new LinkedHashMap<>(m);
        } catch (Exception e) {
            log.warn("보강 기록을 읽지 못함 - pet={}: {}", pet.getPublicId(), e.getMessage());
            return new LinkedHashMap<>();
        }
    }

    private static String write(Map<String, StageState> states) {
        try {
            return JSON.writeValueAsString(states);
        } catch (Exception e) {
            throw new IllegalStateException("보강 기록을 쓰지 못했어요.", e);
        }
    }
}
