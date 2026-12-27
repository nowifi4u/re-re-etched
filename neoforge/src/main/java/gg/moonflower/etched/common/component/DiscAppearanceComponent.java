package gg.moonflower.etched.common.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.StringRepresentable;
import org.apache.commons.lang3.tuple.Pair;

public record DiscAppearanceComponent(int disc, int primary, int secondary, LabelPattern pattern) {
    public static final DiscAppearanceComponent DEFAULT = new DiscAppearanceComponent(0x515151, 0xFFFFFF, 0xFFFFFF, LabelPattern.FLAT);
    public static final Codec<DiscAppearanceComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("disc", DEFAULT.disc).forGetter(DiscAppearanceComponent::disc),
            Codec.INT.optionalFieldOf("primary", DEFAULT.primary).forGetter(DiscAppearanceComponent::primary),
            Codec.INT.optionalFieldOf("secondary", DEFAULT.secondary).forGetter(DiscAppearanceComponent::secondary),
            LabelPattern.CODEC.optionalFieldOf("pattern", DEFAULT.pattern).forGetter(DiscAppearanceComponent::pattern)
    ).apply(instance, DiscAppearanceComponent::new));

    // Amendments reads opaque ARGB through these accessors. Keep the stored RGB values intact.
    public int discColor() { return FastColor.ARGB32.opaque(disc); }
    public int labelPrimaryColor() { return FastColor.ARGB32.opaque(primary); }
    public int labelSecondaryColor() { return FastColor.ARGB32.opaque(secondary); }

    public enum LabelPattern implements StringRepresentable {

        // Both the etching menu and Amendments index the patterns by ordinal.
        FLAT, CROSS, EYE, PARALLEL, STAR, GOLD(true);

        public static final Codec<LabelPattern> CODEC = StringRepresentable.fromEnum(LabelPattern::values).orElse(FLAT);

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

        private final boolean simple;
        private final Pair<ResourceLocation, ResourceLocation> textures;

        LabelPattern() {
            this(false);
        }

        LabelPattern(boolean simple) {
            this.simple = simple;

            String name = this.name().toLowerCase(Locale.ROOT);
            this.textures = Pair.of(
                    ResourceLocation.fromNamespaceAndPath("etched", "textures/item/" + name + "_label" + (simple ? "" : "_top") + ".png"),
                    ResourceLocation.fromNamespaceAndPath("etched", "textures/item/" + name + "_label" + (simple ? "" : "_bottom") + ".png")
            );
        }

        /**
         * @return A pair of {@link ResourceLocation} for a top and bottom texture. If the pattern is simple, both locations are the same.
         */
        public Pair<ResourceLocation, ResourceLocation> getTextures() {
            return this.textures;
        }

        /**
         * @return Whether the label pattern supports two colors.
         */
        public boolean isSimple() {
            return this.simple;
        }

        /**
         * @return Whether this label can be colored
         */
        public boolean isColorable() {
            return this != GOLD;
        }
    }
}
