package com.tamagochi.tamagochi.domain.land;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class LandCatalog {

    private LandCatalog() {}

    public enum Grade { FAMILY, COMMON, RARE, LEGEND }

    public record Family(String key, String name, String prompt) {}

    public record Ink(String id, String emoji, String name, Grade grade, String family, String prompt, String part, Body body,
                      String colors, Boolean paint) {
        public Ink(String id, String emoji, String name, Grade grade, String family, String prompt, String part, Body body) {
            this(id, emoji, name, grade, family, prompt, part, body, null, null);
        }

        public String partOrPrompt() {
            return part != null ? part : prompt;
        }
    }

    public record Region(String id, String emoji, String name, boolean open, List<Ink> inks, List<Integer> discoverAt) {
        public int totalMinutes() {
            return discoverAt.isEmpty() ? 0 : discoverAt.get(discoverAt.size() - 1);
        }
    }

    static final int TIER1_END = 240;
    static final int TIER2_END = 720;
    static final int TIER3_END = 1080;
    static final int TIER1_COUNT = 13;

    public static int costPerMinute(int exploredMinutes) {
        if (exploredMinutes < TIER1_END) return 2;
        if (exploredMinutes < TIER2_END) return 3;
        return 4;
    }

    private static final Map<String, Family> FAMILIES = new LinkedHashMap<>();
    private static final Map<String, Ink> INKS = new LinkedHashMap<>();
    private static final Map<String, Region> REGIONS = new LinkedHashMap<>();
    private static final Map<String, String> HOME = new LinkedHashMap<>();
    private static final Map<String, List<Ink>> HOME_INKS = new LinkedHashMap<>();

    public static Optional<Region> region(String id) {
        return Optional.ofNullable(id == null ? null : REGIONS.get(id));
    }

    public static List<Region> regions() {
        return List.copyOf(REGIONS.values());
    }

    public static Optional<Ink> ink(String id) {
        return Optional.ofNullable(id == null ? null : INKS.get(id));
    }

    public static Optional<Family> family(String key) {
        return Optional.ofNullable(key == null ? null : FAMILIES.get(key));
    }

    public static int familyCount() {
        return FAMILIES.size();
    }

    public static Optional<String> homeRegion(String inkId) {
        return Optional.ofNullable(inkId == null ? null : HOME.get(inkId));
    }

    public static List<Ink> homeInks(String regionId) {
        return HOME_INKS.getOrDefault(regionId, List.of());
    }

    static final int[] ABSORB_RATIO = {0, 35, 60, 85};
    static final int FULL_RATIO = 85;

    static int stageCap(String stage) {
        return switch (stage == null ? "" : stage) {
            case "baby" -> 15;
            case "child" -> 50;
            default -> 90;
        };
    }

    public static int absorbRatio(int units, String stage) {
        return Math.min(ABSORB_RATIO[Math.max(0, Math.min(units, ABSORB_RATIO.length - 1))], stageCap(stage));
    }

    public enum Body {
        HUMAN("a HUMANOID lower body: it stands upright on two ordinary legs and walks like a person",
                "HARD RULE: exactly TWO legs are visible, and the character stands upright on them."),
        QUAD("a FOUR-LEGGED lower body: it walks on four clearly visible legs, all four feet on the ground, with its body held horizontally like an animal (it must NOT stand upright on two legs)",
                "HARD RULE: exactly FOUR legs are visible, all on the ground."),
        DINO("a BIPEDAL DINOSAUR lower body: it walks on two strong dinosaur legs like a velociraptor or a tyrannosaurus, with a hunched forward-leaning torso, a long thick tail held out behind for balance, and three-toed clawed feet",
                "HARD RULE: exactly TWO legs are visible, on a hunched forward-leaning body with a long tail behind it."),
        TANK("a TANK-LIKE lower body: instead of legs it moves on caterpillar treads or big wheels, with a low, wide, armored base",
                "HARD RULE: ZERO legs are visible; the base is treads or wheels."),
        LEGLESS("a LEGLESS single-trunk body: ONE continuous trunk-like body with NO legs, NO feet and NO talons at all; where legs would be, the body continues as a tail (like a serpent, a ghost, a worm or a fish tail, or a jet exhaust), floating or resting smoothly on the ground",
                "HARD RULE: the number of visible legs, feet and talons is ZERO; the lower body is a tail."),
        FLY("a WINGED FLYING build: large prominent wings, flying or hovering in the air in a lifted posture (any legs are small and tucked away)",
                "HARD RULE: the large wings are clearly visible and the pose is airborne.");

        private final String description;
        private final String hardRule;

        Body(String description, String hardRule) {
            this.description = description;
            this.hardRule = hardRule;
        }

        String prompt() {
            return BODY_CHANGE_MARK + " " + description + ". The rest of the body must follow naturally from that. " + hardRule + " ";
        }
    }

    public static final String BODY_CHANGE_MARK = "Change its lower body type to";
    public static final String ORIGIN_TOKEN = "{origin}";
    public static final String FULL_MARK = "FULL TRANSFORMATION: ";
    public static final String TRAITS_TOKEN = "{origin-traits}";

    public static final String INK_STYLE_V0 = "v0";
    public static final String INK_STYLE_V1 = "v1";
    public static final String INK_STYLE_V2 = "v2";
    public static final String INK_STYLE_V3 = "v3";
    static final java.util.Set<String> PAINT_FAMILIES = java.util.Set.of("fire", "ice", "tentacle", "sweet", "cosmic", "ghost", "shadow", "steel");
    public static final String THEME_MARK_V3 = "INK THEME EVOLUTION (v3): ";
    public static final String INK_STYLE_V4 = "v4";
    public static final String INK_STYLE_V5 = "v5";
    public static final String INK_STYLE_V6 = "v6";

    public static boolean isV5(String style) {
        return INK_STYLE_V5.equalsIgnoreCase(style) || isV6(style);
    }

    public static boolean isV6(String style) {
        return INK_STYLE_V6.equalsIgnoreCase(style);
    }

    public static String singleInkPrompt(String inkId, String stage, String style) {
        Ink ink = ink(inkId).orElse(null);
        if (ink == null) return null;
        return ink.grade() == Grade.FAMILY
                ? absorbedPrompt(null, List.of(ink.id()), stage, style)
                : absorbedPrompt(ink.id(), List.of(), stage, style);
    }

    public static String singleInkTheme(String inkId) {
        Ink ink = ink(inkId).orElse(null);
        if (ink == null) return null;
        String theme = ink.grade() == Grade.FAMILY ? inkTheme(null, List.of(ink.id())) : inkTheme(ink.id(), List.of());
        return theme + switch (ink.grade()) {
            case RARE -> " (a RARE ink: let it shape the final form strongly)";
            case LEGEND -> " (a LEGENDARY ink: let it shape the final form boldly and dominantly)";
            default -> "";
        };
    }

    public static String inkTheme(String mainId, List<String> familyIds) {
        Ink main = ink(mainId).filter(i -> i.grade() != Grade.FAMILY).orElse(null);
        List<String> families = familyIds == null ? List.of() : familyIds.stream()
                .map(LandCatalog::ink).flatMap(Optional::stream)
                .filter(i -> i.grade() == Grade.FAMILY).map(Ink::prompt).distinct().toList();
        if (main == null && families.isEmpty()) return null;
        String theme = main != null ? main.name() + " (" + main.prompt() + ")" : String.join(" and ", families);
        return main != null && !families.isEmpty() ? theme + ", mixed with " + String.join(" and ", families) : theme;
    }
    public static final String THEME_MARK_V4 = "INK THEME EVOLUTION (v4): ";

    public static boolean paints(Ink ink) {
        return ink.paint() != null ? ink.paint() : PAINT_FAMILIES.contains(ink.family());
    }

    public static final String THEME_MARK = "INK THEME EVOLUTION: ";
    public static final String THEME_MARK_V2 = "INK THEME EVOLUTION (v2): ";

    public static String absorbedPrompt(String mainId, List<String> familyIds, String stage, String style) {
        if ("baby".equals(stage)) return absorbedPrompt(mainId, familyIds, stage);
        if (INK_STYLE_V1.equalsIgnoreCase(style)) return themePrompt(mainId, familyIds, stage, 1);
        if (INK_STYLE_V2.equalsIgnoreCase(style)) return themePrompt(mainId, familyIds, stage, 2);
        if (INK_STYLE_V3.equalsIgnoreCase(style)) return themePrompt(mainId, familyIds, stage, 3);
        if (INK_STYLE_V4.equalsIgnoreCase(style)) return themePrompt(mainId, familyIds, stage, 4);
        if (isV5(style)) return themePrompt(mainId, familyIds, stage, 3);
        return absorbedPrompt(mainId, familyIds, stage);
    }

    static String themePrompt(String mainId, List<String> familyIds, String stage, int version) {
        boolean v2 = version >= 2;
        Ink main = ink(mainId).filter(i -> i.grade() != Grade.FAMILY).orElse(null);
        List<Ink> familyInks = familyIds == null ? List.of() : familyIds.stream()
                .map(LandCatalog::ink).flatMap(Optional::stream)
                .filter(i -> i.grade() == Grade.FAMILY).distinct().toList();
        List<String> families = familyInks.stream().map(Ink::prompt).distinct().toList();
        boolean paint = version < 3 || (main != null ? paints(main) : familyInks.stream().anyMatch(LandCatalog::paints));
        if (main == null && families.isEmpty()) return null;
        boolean adult = !"child".equals(stage);
        String theme = main != null ? main.prompt() : String.join(" and ", families);
        String mix = main != null && !families.isEmpty() ? " mixed with " + String.join(" and ", families) : "";
        StringBuilder sb = new StringBuilder(version >= 4 ? THEME_MARK_V4 : version == 3 ? THEME_MARK_V3 : v2 ? THEME_MARK_V2 : THEME_MARK);
        sb.append("The player chose this ink theme: ").append(theme).append(mix).append(". ");
        if (v2 && paint) {
            sb.append(main != null && main.colors() != null
                    ? "The theme colors are " + main.colors() + ". "
                    : "The theme colors are the real-life colors of that theme; pick them clearly and use them boldly. ");
        }
        sb
          .append("Like the elemental evolutions of one cute monster family, this creature evolves into the ink-themed version of ITSELF: ")
          .append("the same lovable creature, reborn in that theme. Do NOT glue a foreign part onto it; re-imagine its own body in the theme. ")
          .append("The change must be obvious even as a tiny thumbnail, through all three of these together: ")
          .append(paint
                ? "(1) COLOR: repaint " + (adult ? "almost all (about 80%)" : "most (about 60%)") + " of the body in "
                  + (v2 ? "the theme colors" : "the colors of that theme") + "; its old colors stay only as small accents such as the belly, cheeks or markings. "
                : "(1) COLOR: KEEP the body colors of image 1 exactly (the same main body color, belly and markings): this theme is about shape, not color. "
                  + "New theme parts use deeper or lighter shades of its OWN colors (for example wing membranes in a deeper shade of its body color), "
                  + "with at most one small accent in another color. ")
          .append("(2) MATERIAL: its own surface (fur, skin, shell or metal) becomes the material of that theme all over the body, not in one small spot. ")
          .append("(3) SILHOUETTE: reshape ").append(adult ? "two or three" : "one or two")
          .append(" of its OWN parts (ears, tail, crest, top of the head, cheeks or back) into shapes of that theme so the outline itself changes; ")
          .append("they grow out of its body as soft, rounded shapes. ");
        if (version >= 3 && main == null && !paint) {
            sb.append("Because this is a broad family ink, show it boldly: besides the new parts, add clear theme patterns and one accent color of the theme ")
              .append("over about a third of the body (for example feather patterns and a bright crest color for bird traits), while the main body color stays. ");
        }
        if (version >= 3 && main != null && main.grade() == Grade.RARE) sb.append("This is a RARE ink: make the theme bold and prominent. ");
        if (version >= 3 && main != null && main.grade() == Grade.LEGEND) sb.append("This is a LEGENDARY ink: make the theme dominant and spectacular. ");
        int ratio = main == null ? 0 : absorbRatio(2 + families.size(), stage);
        Body body = main == null || main.grade() == Grade.COMMON || ratio < FULL_RATIO ? null : main.body();
        if (body != null) sb.append(body.prompt());
        return sb.toString().trim();
    }

    public static String absorbedPrompt(String mainId, List<String> familyIds, String stage) {
        Ink main = ink(mainId).filter(i -> i.grade() != Grade.FAMILY).orElse(null);
        List<String> families = familyIds == null ? List.of() : familyIds.stream()
                .map(LandCatalog::ink).flatMap(Optional::stream)
                .filter(i -> i.grade() == Grade.FAMILY).map(Ink::prompt).distinct().toList();
        if (main == null && families.isEmpty()) return null;

        StringBuilder sb = new StringBuilder("Absorbed ink data chosen by the player: ");
        int ratio = main == null ? 0 : absorbRatio(2 + families.size(), stage);
        if (main != null) {
            sb.append(mainText(main.prompt(), main.partOrPrompt(), ratio, main.grade()));
            Body body = main.grade() == Grade.COMMON || ratio < FULL_RATIO ? null : main.body();
            if (body != null) sb.append(body.prompt());
        }
        if (!families.isEmpty()) {
            sb.append("It also carries ").append(String.join(" and ", families))
              .append(". Show this as one or two clearly shaped parts picked from that list (for each), drawn in clean flat colors on the matching body area. ")
              .append("Never spread it as speckles, noise, mottled dots or a texture over the whole body. ");
        }
        if (ratio < FULL_RATIO) sb.append("Keep the doodle's identity and the faction theme.");
        return sb.toString().trim();
    }

    static String mainText(String full, String part, int ratio, Grade grade) {
        if (ratio < 15) return "";
        if (ratio < 35) {
            return "Decoration only: add " + part + " as small accents (colors, textures, tiny parts). "
                    + "The body, posture, number of legs and silhouette stay unchanged. ";
        }
        if (ratio < 55) {
            return "Replace exactly ONE body part (for example the tail, the ears or a crest) with a version that truly has " + part
                    + ". Everything else stays unchanged and recognizable. The creature keeps its posture, its number of legs and its overall body shape. ";
        }
        String o = ORIGIN_TOKEN;
        if (ratio < FULL_RATIO) {
            return "Make " + part + " large, prominent and clearly visible, and add one or two smaller matching details (colors, textures, markings) "
                    + "that spread from it onto the nearby body. The face and head of " + o + " (the creature of image 2)" + TRAITS_TOKEN
                    + ", its posture, its number of legs and its overall body shape stay clearly recognizable. ";
        }
        return FULL_MARK + switch (grade) {
            case COMMON -> "The creature keeps the face and head of " + o + " (the creature of image 2) clearly recognizable, with its own distinctive facial shape"
                    + TRAITS_TOKEN + ", but its whole body becomes the body of a creature that truly has " + full
                    + ": these traits must be clearly visible on the body, limbs and silhouette, not just as small details. ";
            case RARE -> "The body truly takes on " + full + ", but one major body part (its wings or arms) keeps the version of " + o
                    + " with its own texture and shape (for a bird: real feathered wings with separate feather tips, NOT membrane or scaled wings), "
                    + "and the rest of the body clearly shows " + full + ". ";
            default -> "An even blend of " + o + " (from image 2) and a creature that truly has " + full + ": a chimera that clearly shows both. ";
        };
    }

    public static String fillOrigin(String text, String originSubject, String originTraits) {
        if (text == null) return null;
        String subject = originSubject == null || originSubject.isBlank() ? "the ORIGIN creature" : originSubject;
        String traits = originTraits == null || originTraits.isBlank() ? "" : " (" + originTraits + ")";
        return text.replace(ORIGIN_TOKEN, subject).replace(TRAITS_TOKEN, traits);
    }

    static List<Integer> schedule(List<Ink> inks) {
        int legends = (int) inks.stream().filter(i -> i.grade() == Grade.LEGEND).count();
        int tier1 = Math.min(TIER1_COUNT, inks.size() - legends);
        int tier2 = inks.size() - legends - tier1;
        List<Integer> times = new ArrayList<>();
        int prev = 0;
        for (int i = 0; i < tier1; i++) {
            int t = i == 0 ? 1 : (int) Math.round(TIER1_END * Math.pow((i + 1) / (double) tier1, 1.7));
            prev = Math.max(prev + 1, t);
            times.add(prev);
        }
        for (int i = 0; i < tier2; i++) {
            prev = Math.max(prev + 1, TIER1_END + (TIER2_END - TIER1_END) * (i + 1) / tier2);
            times.add(prev);
        }
        for (int i = 0; i < legends; i++) {
            prev = Math.max(prev + 1, TIER2_END + (TIER3_END - TIER2_END) * (i + 1) / legends);
            times.add(prev);
        }
        return List.copyOf(times);
    }

    static final String DIR = "/inks/";

    static {
        JsonNode families = readJson("families.json");
        for (JsonNode f : families) {
            String key = text(f, "key");
            if (FAMILIES.put(key, new Family(key, text(f, "name"), text(f, "prompt"))) != null) throw new IllegalStateException("중복 계열: " + key);
            put(new Ink("family." + key, text(f, "emoji"), text(f, "name") + "의 잉크", Grade.FAMILY, key, text(f, "prompt"), null, null));
        }
        List<JsonNode> regionFiles = new ArrayList<>();
        for (JsonNode id : readJson("regions.json")) regionFiles.add(readJson(id.asText() + ".json"));
        for (JsonNode r : regionFiles) {
            for (JsonNode i : r.get("inks")) {
                String family = text(i, "family");
                if (!FAMILIES.containsKey(family)) throw new IllegalStateException("없는 계열: " + family + " (" + text(i, "id") + ")");
                Grade grade = Grade.valueOf(text(i, "grade"));
                if (grade == Grade.FAMILY) throw new IllegalStateException("계열 잉크는 families.json 에: " + text(i, "id"));
                put(new Ink(text(i, "id"), text(i, "emoji"), text(i, "name"), grade, family, text(i, "prompt"),
                        i.hasNonNull("part") ? i.get("part").asText() : null,
                        i.hasNonNull("body") ? Body.valueOf(i.get("body").asText()) : null,
                        i.hasNonNull("colors") ? i.get("colors").asText() : null,
                        i.hasNonNull("paint") ? i.get("paint").asBoolean() : null));
                HOME.put(text(i, "id"), text(r, "id"));
                HOME_INKS.computeIfAbsent(text(r, "id"), k -> new ArrayList<>()).add(INKS.get(text(i, "id")));
            }
        }
        for (JsonNode r : regionFiles) {
            List<Ink> explore = new ArrayList<>();
            for (JsonNode id : r.get("explore")) {
                Ink ink = INKS.get(id.asText());
                if (ink == null) throw new IllegalStateException("탐험 목록에 없는 잉크: " + id.asText() + " (" + text(r, "id") + ")");
                explore.add(ink);
            }
            boolean open = r.get("open").asBoolean();
            if (open == explore.isEmpty()) throw new IllegalStateException("열린 구역에만 탐험 목록이 있어야 해요: " + text(r, "id"));
            REGIONS.put(text(r, "id"), new Region(text(r, "id"), text(r, "emoji"), text(r, "name"), open, List.copyOf(explore), schedule(explore)));
        }
    }

    private static void put(Ink ink) {
        if (INKS.put(ink.id(), ink) != null) throw new IllegalStateException("중복 잉크: " + ink.id());
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull() || v.asText().isBlank()) throw new IllegalStateException("빈 칸 " + field + ": " + node);
        return v.asText();
    }

    private static JsonNode readJson(String name) {
        try (InputStream in = LandCatalog.class.getResourceAsStream(DIR + name)) {
            if (in == null) throw new IllegalStateException(DIR + name + " 이 없어요");
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(DIR + name + " 을 읽지 못했어요", e);
        }
    }
}
