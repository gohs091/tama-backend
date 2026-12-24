package com.tamagochi.tamagochi.service.owndoodle;

public final class OwnDoodlePrompts {

    private OwnDoodlePrompts() {}

    private static final String SOLID = "Fill the whole body with solid, fully opaque flat colors: even jelly, glass, ice, ghost or water materials are drawn as opaque colors that only LOOK glassy through lighter highlight shades, never see-through or translucent. ";
    private static final String KEEP = "Keep it the SAME individual character: exactly the same colors, markings, accessories, body shape, number of legs and proportions as the reference. Transparent background, no ground, no shadow, no text, no frame, no other characters. ";
    private static final String PIXEL = "Same 16-bit pixel art style as the reference: chunky clearly visible square pixels, bold dark outline, flat two-tone shading, no anti-aliasing, no gradients. ";
    private static final String FRAME = "Single character centered, filling about 70% of the frame.";

    private static final String BACK = "The reference image is a pixel art sprite of a character drawn from the side. Draw the SAME character again, but seen from BEHIND, as the monster of the player in a classic monster battle game. "
            + "The viewer stands directly behind the character and a little to its left, looking the same way it looks: the character walks AWAY from the viewer, toward the upper right of the picture. "
            + "Its rear end (rump, tail, the back of its hind legs, or the back of its cape, shell or wings) is CLOSEST to the viewer and is the largest part of the drawing. Its back runs away from us into the picture. "
            + "Its head is at the FAR end, smaller, partly hidden behind its own shoulders or body: we see only the back of the head and the backs of the ears or horns. Its eyes, nose and mouth are NOT visible. Its chest and belly are NOT visible. "
            + "This must NOT be a side view and NOT a mirrored copy of the reference: if the eyes or the face can be seen, the drawing is wrong. Full body, standing still and ready, in whatever body it has. "
            + PIXEL + SOLID + KEEP + FRAME;

    private static final String THUMB = "The reference image is a pixel art sprite of a pet character. Redraw it as a dynamic close-up for a special-move cut-in: head and upper body only, "
            + "leaning toward the viewer in an excited, determined action pose, three-quarter view facing right, large expressive eyes, filling the frame. "
            + "Style: clean hand-drawn cartoon illustration, NOT pixel art: smooth bold dark outlines, flat cel shading with one shadow tone, glossy eye highlights, cute and lively. "
            + KEEP;

    private static final String THUMB_ADULT = "The reference image is a pixel art sprite of a character in its FINAL evolved form. Redraw it as a dynamic close-up for a special-move cut-in: "
            + "head and upper body (or the front part of its body, whatever body it has), three-quarter view facing right, lunging toward the viewer, filling the frame. "
            + "MOOD: majestic, dignified and powerful, with a calm commanding gaze. It is a grown, awe-inspiring being, NOT a baby and NOT chibi: keep the mature proportions and the face shape of the reference, "
            + "with sharp, confident eyes (no big round sparkly baby eyes, no blush). "
            + "Style: clean hand-drawn cartoon illustration, NOT pixel art: smooth bold dark outlines, flat cel shading with one shadow tone, heroic rather than cute. "
            + "The background must be fully transparent: no backdrop, no dark vignette, no glow, no speed lines, no scenery. "
            + KEEP;

    public static String back(String stage) {
        return BACK;
    }

    public static String thumb(String stage) {
        return "adult".equals(stage) ? THUMB_ADULT : THUMB;
    }
}
