package art.arcane.auramprogression.mixin.adapt;

import art.arcane.adapt.client.protocol.ToastKind;
import art.arcane.adapt.client.ui.kit.UiEase;
import art.arcane.auram.ui.adapt.AdaptDarkPalette;
import art.arcane.auram.client.adapt.AdaptToastStyle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(targets = "art.arcane.adapt.client.hud.ToastLook", remap = false)
abstract class AdaptToastLookMixin implements AdaptToastStyle {
    @Shadow @Final @Mutable int paper;
    @Shadow @Final @Mutable int edge;
    @Shadow @Final @Mutable int well;
    @Shadow @Final @Mutable int title;
    @Shadow @Final @Mutable int body;
    @Shadow @Final @Mutable int leftAccent;
    @Shadow @Final @Mutable int rightAccent;

    @Unique private long auram$colors = Long.MIN_VALUE;

    @Override
    public void auram$darkStyle(ToastKind kind, boolean skill, int lead, int partner) {
        long colors = skill ? (long) (lead & 0xffffff) << 24 | (partner & 0xffffff) : -1L;
        if (auram$colors == colors) return;
        auram$colors = colors;

        int hue = UiEase.mix(AdaptDarkPalette.opaque(lead), AdaptDarkPalette.opaque(partner), 0.5f);
        paper = (AdaptDarkPalette.card(hue, skill, 0) & 0xffffff) | 0xf5000000;
        edge = kind == ToastKind.SIGNATURE ? AdaptDarkPalette.GOLD : AdaptDarkPalette.BORDER;
        well = skill ? AdaptDarkPalette.margin(lead) : AdaptDarkPalette.TRACK;
        title = skill ? AdaptDarkPalette.accent(lead) : AdaptDarkPalette.TEXT;
        body = AdaptDarkPalette.MUTED;
        leftAccent = skill ? AdaptDarkPalette.accent(lead) : AdaptDarkPalette.ACCENT;
        rightAccent = skill ? AdaptDarkPalette.accent(partner) : AdaptDarkPalette.ACCENT;
    }
}
