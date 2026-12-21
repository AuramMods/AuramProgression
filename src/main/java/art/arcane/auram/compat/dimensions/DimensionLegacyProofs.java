package art.arcane.auram.compat.dimensions;

import art.arcane.auram.compat.adapt.LegacyProofs;

public final class DimensionLegacyProofs {
    private DimensionLegacyProofs() {}

    public static void capture(LegacyProofs proofs) {
        var alien = proofs.line("alien", "AuramDimensionJournal");
        alien.dimension("pearl_skin", "enderman");
        alien.dimension("still_air", "shulker");
        alien.dimension("void_anchor", "dragon");

        var arid = proofs.line("arid", "AuramDimensionJournal");
        arid.dimension("caravan_rations", "oasis");
        arid.dimension("sun_tempered", "bandits");
        arid.dimension("pharaohs_guard", "pharaoh");

        var earthling = proofs.line("earthling", "AuramDimensionJournal");
        earthling.dimension("trail_rations", "village");
        earthling.dimension("deep_delver", "diamonds");
        earthling.dimension("blast_cover", "creeper");

        var heavenly = proofs.line("heavenly", "AuramDimensionJournal");
        heavenly.dimension("cloudstep", "skyroot");
        heavenly.dimension("crosswind", "slider");
        heavenly.dimension("sky_vanguard", "valkyrie_queen");

        var hellscape = proofs.line("hellscape", "AuramDimensionJournal");
        hellscape.dimension("cinder_stomach", "blaze");
        hellscape.dimension("ashen_edge", "wither_skeleton");
        hellscape.dimension("withering_resolve", "ancient_debris");

        var nightowl = proofs.line("nightowl", "AuramDimensionJournal");
        nightowl.dimension("dusk_hunter", "naga");
        nightowl.dimension("winter_hide", "alpha_yeti");
        nightowl.dimension("twilight_recovery", "lich");

        var soul = proofs.line("soul", "AuramDimensionJournal");
        soul.dimension("quiet_soles", "echoing_forest");
        soul.dimension("sonic_ward", "temple");
        soul.dimension("soul_insulation", "reinforced_echo");

        var umbral = proofs.line("umbral", "AuramDimensionJournal");
        umbral.dimension("gloam_sight", "caverns");
        umbral.dimension("night_skin", "rockshroom");
        umbral.dimension("shadow_feed", "hunter");
    }
}
