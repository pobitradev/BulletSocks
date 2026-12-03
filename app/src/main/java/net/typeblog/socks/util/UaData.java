package net.typeblog.socks.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * UA dataset for the built-in browser (v1.3): the device catalog,
 * country/locale table, Android build table and app-version constants
 * carried over verbatim from the ProxyPulse Android UA pool
 * (com.pobitradev.proxypulse.core.UaGen) so BulletSocks generates
 * exactly the same strings as our other tools.
 *
 * Versions (ua-generator-version-state, checked 2026-11-30):
 * Chrome 158.0.8127.92, Facebook FBAV 589.0.0.37.55 (FBBV 707814102),
 * Instagram 457.0.0.55.73 (arm64 code 386314341).
 */
public final class UaData {
    private UaData() {}

    public static final String CHROME_FULL = "158.0.8127.92";
    public static final String FB_VERSION = "589.0.0.37.55";
    public static final String FB_BUILD = "707814102";
    public static final String IG_VERSION = "457.0.0.55.73";
    public static final String IG_CODE = "386314341";

    public static final String[][] COUNTRIES = {
            {"US", "United States (US)", "en_US"},
            {"GB", "United Kingdom (GB)", "en_GB"},
            {"BD", "Bangladesh (BD)", "bn_BD"},
            {"IN", "India (IN)", "en_IN"},
            {"CA", "Canada (CA)", "en_CA"},
            {"AU", "Australia (AU)", "en_AU"},
            {"DE", "Germany (DE)", "de_DE"},
            {"FR", "France (FR)", "fr_FR"},
            {"JP", "Japan (JP)", "ja_JP"},
            {"KR", "South Korea (KR)", "ko_KR"},
            {"SG", "Singapore (SG)", "en_SG"},
            {"MY", "Malaysia (MY)", "ms_MY"},
            {"ID", "Indonesia (ID)", "id_ID"},
            {"PH", "Philippines (PH)", "en_PH"},
            {"BR", "Brazil (BR)", "pt_BR"},
            {"MX", "Mexico (MX)", "es_MX"},
            {"NL", "Netherlands (NL)", "nl_NL"},
            {"IT", "Italy (IT)", "it_IT"},
            {"ES", "Spain (ES)", "es_ES"},
            {"AE", "United Arab Emirates (AE)", "ar_AE"},
            {"SA", "Saudi Arabia (SA)", "ar_SA"},
            {"ZA", "South Africa (ZA)", "en_ZA"},
            {"NZ", "New Zealand (NZ)", "en_NZ"},
            {"SE", "Sweden (SE)", "sv_SE"},
            {"NO", "Norway (NO)", "nb_NO"},
            {"CH", "Switzerland (CH)", "de_CH"},
            {"TR", "Turkey (TR)", "tr_TR"},
            {"TH", "Thailand (TH)", "th_TH"},
            {"VN", "Vietnam (VN)", "vi_VN"},
            {"PK", "Pakistan (PK)", "en_PK"},
    
            {"PT", "Portugal (PT)", "pt_PT"},
            {"PL", "Poland (PL)", "pl_PL"},
            {"EG", "Egypt (EG)", "ar_EG"},
            {"RU", "Russia (RU)", "ru_RU"},
            {"UA", "Ukraine (UA)", "uk_UA"},
            {"CN", "China (CN)", "zh_CN"},
            {"TW", "Taiwan (TW)", "zh_TW"},
            {"IN", "India (IN) — Hindi", "hi_IN"},
            {"PK", "Pakistan (PK) — Urdu", "ur_PK"},
            {"PH", "Philippines (PH) — Filipino", "fil_PH"},};

    public static String localeForCountry(String country) {
        for (String[] row : COUNTRIES) {
            if (row[0].equals(country)) return row[2];
        }
        return "en_US";
    }

    public static final class ADevice {
        public final String brand, name, code;
        public final boolean tablet;
        /** Instagram descriptor fields present (v2.5: always true — kept for the ADevice contract). */
        public final boolean full;
        public final int dpi;
        public final String res, codename, chipset;
        public final String[] versions;
        /** Observed build per version (parallel to versions; null = generic build table). */
        public final String[] builds;

        ADevice(String brand, String name, String code, boolean tablet, String versBuilds,
                int dpi, String res, String codename, String chipset) {
            this.brand = brand; this.name = name; this.code = code; this.tablet = tablet;
            this.full = dpi > 0;
            this.dpi = dpi; this.res = res; this.codename = codename; this.chipset = chipset;
            String[] parts = versBuilds.split(",");
            this.versions = new String[parts.length];
            this.builds = new String[parts.length];
            for (int i = 0; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                this.versions[i] = parts[i].substring(0, eq);
                String b = parts[i].substring(eq + 1);
                this.builds[i] = b.isEmpty() ? null : b;
            }
        }

        public boolean hasVersion(String v) {
            for (String x : versions) if (x.equals(v)) return true;
            return false;
        }

        public String buildFor(String v) {
            for (int i = 0; i < versions.length; i++) {
                if (versions[i].equals(v)) return builds[i];
            }
            return null;
        }
    }

    private static ADevice ad(String brand, String name, String code, boolean tablet, String versBuilds) {
        return new ADevice(brand, name, code, tablet, versBuilds, 0, null, null, null);
    }

    private static ADevice adf(String brand, String name, String code, boolean tablet, String versBuilds,
                               int dpi, String res, String codename, String chipset) {
        return new ADevice(brand, name, code, tablet, versBuilds, dpi, res, codename, chipset);
    }

    public static final ADevice[] ANDROID_DEVICES = {
            adf("Honor", "HONOR 200", "ELI-NX9", false, "14=,15=,16=", 436, "1200x2664", "HNELIX", "crow"),
            adf("Honor", "HONOR Magic6 Pro", "BVL-N49", false, "14=,15=,16=", 453, "1280x2800", "HNBVL", "pineapple"),
            adf("Honor", "HONOR X9b", "ALI-NX1", false, "13=,14=,15=", 431, "1220x2652", "HNALI-Q", "parrot"),
            adf("Infinix", "Infinix Note 40", "X6853", false, "14=,15=", 393, "1080x2436", "Infinix-X6853", "mt6789"),
            adf("Infinix", "Infinix Hot 50 Pro+", "X6880", false, "14=,15=", 393, "1080x2436", "Infinix-X6880", "mt6789"),
            adf("Infinix", "Infinix GT 20 Pro", "X6871", false, "14=,15=", 388, "1080x2436", "Infinix-X6871", "mt6896"),
            adf("Motorola", "Moto G 2025", "moto g - 2025", false, "16=W1VKS36H.9-12-10-5", 262, "720x1604", "kansas", "mt6835"),
            adf("Motorola", "Moto G 2026", "moto g - 2026", false, "16=W1WN36.18-114-3-1", 262, "720x1604", "nevada", "mt6835"),
            adf("Motorola", "Moto G Play 2026", "moto g play - 2026", false, "16=W1WNS36.18-28-3-2", 262, "720x1604", "nevada", "mt6835"),
            adf("Motorola", "Moto G Power 2025", "moto g power - 2025", false, "16=W1VES36H.10-12-10-7", 385, "1080x2388", "vegas", "mt6835"),
            adf("Motorola", "Moto G Power 2026", "moto g power - 2026", false, "16=W1WEOS36.48-48-3", 385, "1080x2388", "vegas", "mt6835"),
            adf("Motorola", "Moto G Stylus 2025", "moto g stylus - 2025", false, "16=W1VAS36.62-22-16-16", 444, "1220x2712", "mona", "parrot"),
            adf("Motorola", "Moto G Stylus 2026", "moto g stylus - 2026", false, "16=W2WDS36.68-32-4-1-2", 444, "1220x2712", "dallas", "parrot"),
            adf("Motorola", "Moto G84", "XT2347-2", false, "13=,14=,15=", 405, "1080x2400", "bangkk", "holi"),
            adf("Motorola", "Motorola Edge 2025", "motorola edge 2025", false, "16=U1RSVU41T.17-83-5", 444, "1220x2712", "oulu", "mt6878"),
            adf("Motorola", "Motorola Edge 50 Pro", "XT2403-2", false, "14=,15=,16=", 446, "1220x2712", "eqe", "crow"),
            adf("Motorola", "Motorola Edge 60", "motorola edge 60", false, "16=W1VCS36H.14-20-19-4", 446, "1220x2712", "scout", "mt6878"),
            adf("Motorola", "Motorola Edge 60 Fusion", "motorola edge 60 fusion", false, "16=W1VCS36H.14-20-19-3", 446, "1220x2712", "scout", "mt6878"),
            adf("Motorola", "Motorola Edge 60 Stylus", "motorola edge 60 stylus", false, "16=W1VBS36.62-22-17-2", 444, "1220x2712", "scout", "parrot"),
            adf("Motorola", "Motorola Razr 2025", "motorola razr 2025", false, "15=V2UCS35.55-83-3-3", 413, "1080x2640", "aito", "mt6878"),
            adf("Motorola", "Motorola Razr 2026", "motorola razr 2026", false, "16=W3WC36.20-28-4-1", 413, "1080x2640", "aito", "mt6878"),
            adf("Motorola", "Motorola Edge 50", "XT2407-1", false, "14=,15=,16=", 446, "1220x2712", "tank", "diwali"),
            adf("Motorola", "Motorola Edge 40", "XT2303-2", false, "13=,14=,15=", 402, "1080x2400", "lyriq", "mt6891"),
            adf("Motorola", "Moto G54", "XT2343-2", false, "13=,14=,15=", 405, "1080x2400", "cancunf", "mt6855"),
            adf("Motorola", "Moto G35", "XT2433-1", false, "14=,15=,16=", 392, "1080x2400", "manila", "ums9230"),
            adf("Nothing", "Nothing Phone (2)", "A065", false, "13=,14=,15=,16=", 394, "1080x2412", "Pong", "taro"),
            adf("Nothing", "Nothing Phone (2a)", "A142", false, "14=,15=,16=", 394, "1080x2412", "Pacman", "mt6886"),
            adf("Nothing", "Nothing Phone (3)", "A024", false, "15=,16=", 460, "1260x2800", "Metroid", "sun"),
            adf("OnePlus", "OnePlus 12", "CPH2581", false, "14=,15=,16=", 510, "1440x3168", "waffle", "pineapple"),
            adf("OnePlus", "OnePlus 13", "CPH2653", false, "15=,16=,17=", 640, "1440x3168", "OP5D55L1", "qcom"),
            adf("OnePlus", "OnePlus Nord 4", "CPH2663", false, "14=,15=,16=", 450, "1240x2772", "avalon", "pineapple"),
            adf("OnePlus", "OnePlus Nord CE4", "CPH2613", false, "14=,15=", 394, "1080x2412", "benz", "crow"),
            adf("Oppo", "OPPO Find X8", "CPH2651", false, "15=,16=", 460, "1256x2760", "CPH2651", "mt6991"),
            adf("Oppo", "OPPO Reno12", "CPH2625", false, "14=,15=,16=", 394, "1080x2412", "CPH2625", "mt6878"),
            adf("Oppo", "OPPO Reno11", "CPH2599", false, "13=,14=,15=", 394, "1080x2412", "OP5ABFL1", "mt6877"),
            adf("Pixel", "Pixel 10", "Pixel 10", false, "16=BP2A.250805.005,17=BP3A.260705.003", 422, "1080x2424", "frankel", "laguna"),
            adf("Pixel", "Pixel 10 Pro", "Pixel 10 Pro", false, "16=BP2A.250805.005,17=BP3A.260705.003", 495, "1280x2856", "blazer", "laguna"),
            adf("Pixel", "Pixel 10 Pro XL", "Pixel 10 Pro XL", false, "16=BP2A.250805.005,17=BP3A.260705.003", 486, "1344x2992", "mustang", "laguna"),
            adf("Pixel", "Pixel 10a", "Pixel 10a", false, "16=BP2A.250805.005,17=BP3A.260705.003", 422, "1080x2424", "stallion", "zumapro"),
            adf("Pixel", "Pixel 11", "Pixel 11", false, "17=BP3A.260705.003", 422, "1080x2424", "cubs", "malibu"),
            adf("Pixel", "Pixel 11 Pro", "Pixel 11 Pro", false, "17=BP3A.260705.003", 495, "1280x2856", "grizzly", "malibu"),
            adf("Pixel", "Pixel 11 Pro XL", "Pixel 11 Pro XL", false, "17=BP3A.260705.003", 486, "1344x2992", "kodiak", "malibu"),
            adf("Pixel", "Pixel 6", "Pixel 6", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 411, "1080x2400", "oriole", "gs101"),
            adf("Pixel", "Pixel 6 Pro", "Pixel 6 Pro", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 512, "1440x3120", "raven", "gs101"),
            adf("Pixel", "Pixel 7", "Pixel 7", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 416, "1080x2400", "panther", "gs201"),
            adf("Pixel", "Pixel 7 Pro", "Pixel 7 Pro", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 512, "1440x3120", "cheetah", "gs201"),
            adf("Pixel", "Pixel 8", "Pixel 8", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 428, "1080x2400", "shiba", "zuma"),
            adf("Pixel", "Pixel 8 Pro", "Pixel 8 Pro", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 489, "1344x2992", "husky", "zuma"),
            adf("Pixel", "Pixel 9", "Pixel 9", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 422, "1080x2424", "tokay", "zumapro"),
            adf("Pixel", "Pixel 9 Pro", "Pixel 9 Pro", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 495, "1280x2856", "caiman", "zumapro"),
            adf("Pixel", "Pixel 9 Pro XL", "Pixel 9 Pro XL", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 486, "1344x2992", "komodo", "zumapro"),
            adf("Pixel", "Pixel 9a", "Pixel 9a", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 422, "1080x2424", "tegu", "zumapro"),
            adf("Pixel", "Pixel 8a", "Pixel 8a", false, "14=,15=,16=,17=", 430, "1080x2400", "akita", "zuma"),
            adf("Pixel", "Pixel 7a", "Pixel 7a", false, "13=,14=,15=,16=,17=", 429, "1080x2400", "lynx", "gs201"),
            adf("Pixel", "Pixel 6a", "Pixel 6a", false, "13=,14=,15=,16=", 429, "1080x2400", "bluejay", "gs101"),
            adf("Pixel", "Pixel 9 Pro Fold", "Pixel 9 Pro Fold", false, "14=,15=,16=,17=", 373, "2076x2152", "comet", "zumapro"),
            adf("Realme", "realme 9i", "RMX3286", false, "13=", 408, "1080x2412", "RE54B4L1", "mt6781"),
            adf("Realme", "realme GT 6", "RMX3851", false, "14=,15=,16=", 450, "1264x2780", "RMX3851", "pineapple"),
            adf("Realme", "realme 12 Pro+", "RMX3840", false, "14=,15=", 394, "1080x2412", "RMX3840", "parrot"),
            adf("Realme", "realme Note 50", "RMX3834", false, "13=,14=", 260, "720x1600", "RMX3834", "ums9230"),
            adf("Samsung", "Galaxy A14 5G", "SM-A146U", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015", 400, "1080x2408", "a14xm", "mt6833"),
            adf("Samsung", "Galaxy A14 5G", "SM-A146U1", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015", 400, "1080x2408", "a14xm", "mt6833"),
            adf("Samsung", "Galaxy A15 5G", "SM-A156U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 396, "1080x2340", "a15x", "mt6835"),
            adf("Samsung", "Galaxy A15 5G", "SM-A156U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 396, "1080x2340", "a15x", "mt6835"),
            adf("Samsung", "Galaxy A16 5G", "SM-A166B", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a16x", "s5e8535"),
            adf("Samsung", "Galaxy A16 5G", "SM-A166U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a16x", "s5e8535"),
            adf("Samsung", "Galaxy A16 5G", "SM-A166U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a16x", "s5e8535"),
            adf("Samsung", "Galaxy A17 5G", "SM-A176B", false, "16=BP2A.250805.005", 385, "1080x2340", "a17x", "s5e8535"),
            adf("Samsung", "Galaxy A17 5G", "SM-A176U", false, "16=BP2A.250805.005", 385, "1080x2340", "a17x", "s5e8535"),
            adf("Samsung", "Galaxy A17 5G", "SM-A176U1", false, "16=BP2A.250805.005", 385, "1080x2340", "a17x", "s5e8535"),
            adf("Samsung", "Galaxy A25 5G", "SM-A256B", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 396, "1080x2340", "a25x", "s5e8825"),
            adf("Samsung", "Galaxy A25 5G", "SM-A256U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 396, "1080x2340", "a25x", "s5e8825"),
            adf("Samsung", "Galaxy A25 5G", "SM-A256U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 396, "1080x2340", "a25x", "s5e8825"),
            adf("Samsung", "Galaxy A26 5G", "SM-A266B", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a26x", "s5e8835"),
            adf("Samsung", "Galaxy A26 5G", "SM-A266U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a26x", "s5e8835"),
            adf("Samsung", "Galaxy A26 5G", "SM-A266U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a26x", "s5e8835"),
            adf("Samsung", "Galaxy A27 5G", "SM-A276B", false, "16=BP2A.250805.005", 385, "1080x2340", "a27x", "parrot"),
            adf("Samsung", "Galaxy A27 5G", "SM-A276U", false, "16=BP2A.250805.005", 385, "1080x2340", "a27x", "parrot"),
            adf("Samsung", "Galaxy A27 5G", "SM-A276U1", false, "16=BP2A.250805.005", 385, "1080x2340", "a27x", "parrot"),
            adf("Samsung", "Galaxy A35 5G", "SM-A356B", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 390, "1080x2340", "a35x", "s5e8835"),
            adf("Samsung", "Galaxy A35 5G", "SM-A356U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 390, "1080x2340", "a35x", "s5e8835"),
            adf("Samsung", "Galaxy A35 5G", "SM-A356U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 390, "1080x2340", "a35x", "s5e8835"),
            adf("Samsung", "Galaxy A36 5G", "SM-A366B", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a36x", "parrot"),
            adf("Samsung", "Galaxy A36 5G", "SM-A366U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a36x", "parrot"),
            adf("Samsung", "Galaxy A36 5G", "SM-A366U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a36x", "parrot"),
            adf("Samsung", "Galaxy A37 5G", "SM-A376B", false, "16=BP2A.250805.005", 385, "1080x2340", "a37x", "s5e8845"),
            adf("Samsung", "Galaxy A37 5G", "SM-A376U", false, "16=BP2A.250805.005", 385, "1080x2340", "a37x", "s5e8845"),
            adf("Samsung", "Galaxy A37 5G", "SM-A376U1", false, "16=BP2A.250805.005", 385, "1080x2340", "a37x", "s5e8845"),
            adf("Samsung", "Galaxy A54 5G", "SM-A546U", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 403, "1080x2340", "a54x", "s5e8835"),
            adf("Samsung", "Galaxy A54 5G", "SM-A546U1", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 403, "1080x2340", "a54x", "s5e8835"),
            adf("Samsung", "Galaxy A55 5G", "SM-A556B", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 396, "1080x2340", "a55x", "s5e8845"),
            adf("Samsung", "Galaxy A56 5G", "SM-A566B", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a56x", "s5e8855"),
            adf("Samsung", "Galaxy A56 5G", "SM-A566U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a56x", "s5e8855"),
            adf("Samsung", "Galaxy A56 5G", "SM-A566U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "a56x", "s5e8855"),
            adf("Samsung", "Galaxy A57 5G", "SM-A576B", false, "16=BP2A.250805.005", 385, "1080x2340", "a57x", "s5e8865"),
            adf("Samsung", "Galaxy A57 5G", "SM-A576U", false, "16=BP2A.250805.005", 385, "1080x2340", "a57x", "s5e8865"),
            adf("Samsung", "Galaxy A57 5G", "SM-A576U1", false, "16=BP2A.250805.005", 385, "1080x2340", "a57x", "s5e8865"),
            adf("Samsung", "Galaxy S23", "SM-S911B", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 422, "1080x2340", "dm1q", "kalama"),
            adf("Samsung", "Galaxy S23", "SM-S911U", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 422, "1080x2340", "dm1q", "kalama"),
            adf("Samsung", "Galaxy S23", "SM-S911U1", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 422, "1080x2340", "dm1q", "kalama"),
            adf("Samsung", "Galaxy S23 FE", "SM-S711U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 403, "1080x2340", "r11q", "taro"),
            adf("Samsung", "Galaxy S23 FE", "SM-S711U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 403, "1080x2340", "r11q", "taro"),
            adf("Samsung", "Galaxy S23 Ultra", "SM-S918B", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 500, "1440x3088", "dm3q", "kalama"),
            adf("Samsung", "Galaxy S23 Ultra", "SM-S918U", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 500, "1440x3088", "dm3q", "kalama"),
            adf("Samsung", "Galaxy S23 Ultra", "SM-S918U1", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 500, "1440x3088", "dm3q", "kalama"),
            adf("Samsung", "Galaxy S23+", "SM-S916B", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 390, "1080x2340", "dm2q", "kalama"),
            adf("Samsung", "Galaxy S23+", "SM-S916U", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 390, "1080x2340", "dm2q", "kalama"),
            adf("Samsung", "Galaxy S23+", "SM-S916U1", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 390, "1080x2340", "dm2q", "kalama"),
            adf("Samsung", "Galaxy S24", "SM-S921B", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 416, "1080x2340", "e1s", "s5e9945"),
            adf("Samsung", "Galaxy S24", "SM-S921U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 416, "1080x2340", "e1s", "s5e9945"),
            adf("Samsung", "Galaxy S24", "SM-S921U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 416, "1080x2340", "e1s", "s5e9945"),
            adf("Samsung", "Galaxy S24 FE", "SM-S721U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "r12s", "s5e9945"),
            adf("Samsung", "Galaxy S24 FE", "SM-S721U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "r12s", "s5e9945"),
            adf("Samsung", "Galaxy S24 Ultra", "SM-S928B", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 505, "1440x3120", "e3q", "pineapple"),
            adf("Samsung", "Galaxy S24 Ultra", "SM-S928U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 505, "1440x3120", "e3q", "pineapple"),
            adf("Samsung", "Galaxy S24 Ultra", "SM-S928U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 505, "1440x3120", "e3q", "pineapple"),
            adf("Samsung", "Galaxy S24+", "SM-S926B", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "e2q", "pineapple"),
            adf("Samsung", "Galaxy S24+", "SM-S926U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "e2q", "pineapple"),
            adf("Samsung", "Galaxy S24+", "SM-S926U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "e2q", "pineapple"),
            adf("Samsung", "Galaxy S25", "SM-S931B", false, "15=AP3A.240905.015,16=BP2A.250805.005", 416, "1080x2340", "pa1q", "sun"),
            adf("Samsung", "Galaxy S25", "SM-S931U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 416, "1080x2340", "pa1q", "sun"),
            adf("Samsung", "Galaxy S25", "SM-S931U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 416, "1080x2340", "pa1q", "sun"),
            adf("Samsung", "Galaxy S25 Edge", "SM-S937U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "psq", "sun"),
            adf("Samsung", "Galaxy S25 Edge", "SM-S937U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "psq", "sun"),
            adf("Samsung", "Galaxy S25 FE", "SM-S731B", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "r13s", "s5e9945"),
            adf("Samsung", "Galaxy S25 FE", "SM-S731U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "r13s", "s5e9945"),
            adf("Samsung", "Galaxy S25 FE", "SM-S731U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 385, "1080x2340", "r13s", "s5e9945"),
            adf("Samsung", "Galaxy S25 Ultra", "SM-S938B", false, "15=AP3A.240905.015,16=BP2A.250805.005", 498, "1440x3120", "pa3q", "sun"),
            adf("Samsung", "Galaxy S25 Ultra", "SM-S938U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 498, "1440x3120", "pa3q", "sun"),
            adf("Samsung", "Galaxy S25 Ultra", "SM-S938U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 498, "1440x3120", "pa3q", "sun"),
            adf("Samsung", "Galaxy S25+", "SM-S936B", false, "15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "pa2q", "sun"),
            adf("Samsung", "Galaxy S25+", "SM-S936U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "pa2q", "sun"),
            adf("Samsung", "Galaxy S25+", "SM-S936U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 513, "1440x3120", "pa2q", "sun"),
            adf("Samsung", "Galaxy S26", "SM-S942B", false, "16=BP2A.250805.005", 409, "1080x2340", "m1s", "s5e9965"),
            adf("Samsung", "Galaxy S26", "SM-S942U", false, "16=BP2A.250805.005", 409, "1080x2340", "m1s", "s5e9965"),
            adf("Samsung", "Galaxy S26", "SM-S942U1", false, "16=BP2A.250805.005", 409, "1080x2340", "m1s", "s5e9965"),
            adf("Samsung", "Galaxy S26 Ultra", "SM-S948B", false, "16=BP2A.250805.005", 498, "1440x3120", "m3q", "sun"),
            adf("Samsung", "Galaxy S26 Ultra", "SM-S948U", false, "16=BP2A.250805.005", 498, "1440x3120", "m3q", "sun"),
            adf("Samsung", "Galaxy S26 Ultra", "SM-S948U1", false, "16=BP2A.250805.005", 498, "1440x3120", "m3q", "sun"),
            adf("Samsung", "Galaxy S26+", "SM-S947B", false, "16=BP2A.250805.005", 513, "1440x3120", "m2s", "s5e9965"),
            adf("Samsung", "Galaxy S26+", "SM-S947U", false, "16=BP2A.250805.005", 513, "1440x3120", "m2s", "s5e9965"),
            adf("Samsung", "Galaxy S26+", "SM-S947U1", false, "16=BP2A.250805.005", 513, "1440x3120", "m2s", "s5e9965"),
            adf("Samsung", "Galaxy Z Flip5", "SM-F731U", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 426, "1080x2640", "b5q", "kalama"),
            adf("Samsung", "Galaxy Z Flip5", "SM-F731U1", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 426, "1080x2640", "b5q", "kalama"),
            adf("Samsung", "Galaxy Z Flip6", "SM-F741U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 426, "1080x2640", "b6q", "pineapple"),
            adf("Samsung", "Galaxy Z Flip6", "SM-F741U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 426, "1080x2640", "b6q", "pineapple"),
            adf("Samsung", "Galaxy Z Flip7", "SM-F766U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 397, "1080x2520", "b7q", "s5e9955"),
            adf("Samsung", "Galaxy Z Flip7", "SM-F766U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 397, "1080x2520", "b7q", "s5e9955"),
            adf("Samsung", "Galaxy Z Flip7 FE", "SM-F761U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 426, "1080x2640", "b7r", "s5e9945"),
            adf("Samsung", "Galaxy Z Flip7 FE", "SM-F761U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 426, "1080x2640", "b7r", "s5e9945"),
            adf("Samsung", "Galaxy Z Flip8", "SM-F776U", false, "16=BP2A.250805.005", 397, "1080x2520", "b8q", "sun"),
            adf("Samsung", "Galaxy Z Flip8", "SM-F776U1", false, "16=BP2A.250805.005", 397, "1080x2520", "b8q", "sun"),
            adf("Samsung", "Galaxy Z Fold5", "SM-F946U", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 373, "1812x2176", "q5q", "kalama"),
            adf("Samsung", "Galaxy Z Fold5", "SM-F946U1", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 373, "1812x2176", "q5q", "kalama"),
            adf("Samsung", "Galaxy Z Fold6", "SM-F956U", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 374, "1856x2160", "q6q", "pineapple"),
            adf("Samsung", "Galaxy Z Fold6", "SM-F956U1", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 374, "1856x2160", "q6q", "pineapple"),
            adf("Samsung", "Galaxy Z Fold7", "SM-F966U", false, "15=AP3A.240905.015,16=BP2A.250805.005", 368, "1968x2184", "q7q", "sun"),
            adf("Samsung", "Galaxy Z Fold7", "SM-F966U1", false, "15=AP3A.240905.015,16=BP2A.250805.005", 368, "1968x2184", "q7q", "sun"),
            adf("Samsung", "Galaxy Z Fold8", "SM-F971U", false, "16=BP2A.250805.005", 403, "1828x2448", "q8q", "sun"),
            adf("Samsung", "Galaxy Z Fold8", "SM-F971U1", false, "16=BP2A.250805.005", 403, "1828x2448", "q8q", "sun"),
            adf("Samsung", "Galaxy Z Fold8 Ultra", "SM-F976U", false, "16=BP2A.250805.005", 422, "2256x2504", "q8xq", "sun"),
            adf("Samsung", "Galaxy Z Fold8 Ultra", "SM-F976U1", false, "16=BP2A.250805.005", 422, "2256x2504", "q8xq", "sun"),
            adf("Samsung", "Galaxy S22", "SM-S901B", false, "13=,14=,15=,16=", 422, "1080x2340", "r0s", "s5e9925"),
            adf("Samsung", "Galaxy S22+", "SM-S906B", false, "13=,14=,15=,16=", 393, "1080x2340", "g0s", "s5e9925"),
            adf("Samsung", "Galaxy S22 Ultra", "SM-S908B", false, "13=,14=,15=,16=", 500, "1440x3088", "b0s", "s5e9925"),
            adf("Samsung", "Galaxy A34 5G", "SM-A346B", false, "13=,14=,15=,16=", 390, "1080x2340", "a34x", "mt6877"),
            adf("Samsung", "Galaxy A15", "SM-A155F", false, "14=,15=,16=", 396, "1080x2340", "a15", "mt6789"),
            adf("Samsung", "Galaxy A05s", "SM-A057F", false, "13=,14=,15=", 393, "1080x2400", "a05s", "bengal"),
            adf("Samsung", "Galaxy M55 5G", "SM-M556B", false, "14=,15=,16=", 393, "1080x2400", "m55x", "diwali"),
            adf("Samsung", "Galaxy M35 5G", "SM-M356B", false, "14=,15=,16=", 390, "1080x2340", "m35x", "s5e8835"),
            adf("Samsung", "Galaxy Z Flip4", "SM-F721B", false, "13=,14=,15=,16=", 426, "1080x2640", "b4q", "taro"),
            adf("Samsung", "Galaxy Z Fold4", "SM-F936B", false, "13=,14=,15=,16=", 373, "1812x2176", "q4q", "taro"),
            adf("Tecno", "TECNO Camon 30", "CL6", false, "14=,15=", 393, "1080x2436", "TECNO-CL6", "mt6789"),
            adf("Tecno", "TECNO Spark 20 Pro", "KJ6", false, "13=,14=", 396, "1080x2460", "TECNO-KJ6", "mt6789"),
            adf("Tecno", "TECNO Pova 6", "LI9", false, "14=,15=", 393, "1080x2436", "TECNO-LI9", "mt6833"),
            adf("Vivo", "vivo X200", "V2415", false, "15=,16=", 460, "1260x2800", "PD2415", "mt6991"),
            adf("Vivo", "vivo V40", "V2348", false, "14=,15=,16=", 453, "1260x2800", "PD2348", "crow"),
            adf("Vivo", "vivo V30", "V2318", false, "14=,15=", 453, "1260x2800", "V2318", "crow"),
            adf("Xiaomi", "POCO F6", "24069PC21G", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "peridot", "qcom"),
            adf("Xiaomi", "POCO F7", "25053PC47G", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 447, "1280x2772", "onyx", "qcom"),
            adf("Xiaomi", "POCO F8 Pro", "2510DPC44G", false, "16=BP2A.250805.005,17=BP3A.260705.003", 419, "1156x2510", "annibale", "qcom"),
            adf("Xiaomi", "POCO X4 Pro 5G", "2201116PG", false, "13=TKQ1.221114.001,14=UP1A.231005.007", 395, "1080x2400", "veux", "qcom"),
            adf("Xiaomi", "POCO X4 Pro 5G", "2201116PI", false, "13=TKQ1.221114.001,14=UP1A.231005.007", 395, "1080x2400", "veux", "qcom"),
            adf("Xiaomi", "POCO X5 Pro 5G", "22101320G", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 395, "1080x2400", "redwood", "qcom"),
            adf("Xiaomi", "POCO X5 Pro 5G", "22101320I", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 395, "1080x2400", "redwood", "qcom"),
            adf("Xiaomi", "POCO X6 5G", "23122PCD1G", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 446, "1220x2712", "garnet", "qcom"),
            adf("Xiaomi", "POCO X6 5G", "23122PCD1I", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 446, "1220x2712", "garnet", "qcom"),
            adf("Xiaomi", "POCO X6 Pro", "2311DRK48G", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "duchamp", "mt6897"),
            adf("Xiaomi", "POCO X7 Pro", "2412DPC0AG", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 446, "1220x2712", "rodin", "mt6899"),
            adf("Xiaomi", "Redmi Note 10 Pro", "M2101K6G", false, "13=TKQ1.221114.001,14=UP1A.231005.007", 395, "1080x2400", "sweet", "qcom"),
            adf("Xiaomi", "Redmi Note 10 Pro", "M2101K6P", false, "13=TKQ1.221114.001,14=UP1A.231005.007", 395, "1080x2400", "sweet", "qcom"),
            adf("Xiaomi", "Redmi Note 11", "2201117TG", false, "13=TKQ1.221114.001", 432, "1080x2400", "spes", "qcom"),
            adf("Xiaomi", "Redmi Note 11", "2201117TY", false, "13=TKQ1.221114.001", 432, "1080x2400", "spes", "qcom"),
            adf("Xiaomi", "Redmi Note 12 Pro 5G", "22101316G", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 395, "1080x2400", "ruby", "mt6877"),
            adf("Xiaomi", "Redmi Note 12 Pro 5G", "22101316I", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 395, "1080x2400", "ruby", "mt6877"),
            adf("Xiaomi", "Redmi Note 13 Pro 5G", "2312DRA50G", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "garnet", "qcom"),
            adf("Xiaomi", "Redmi Note 13 Pro 5G", "2312DRA50I", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "garnet", "qcom"),
            adf("Xiaomi", "Redmi Note 13 Pro+ 5G", "23090RA98G", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "zircon", "mt6886"),
            adf("Xiaomi", "Redmi Note 13 Pro+ 5G", "23090RA98I", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "zircon", "mt6886"),
            adf("Xiaomi", "Redmi Note 14 Pro 5G", "24090RA29G", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 446, "1220x2712", "malachite", "mt6878"),
            adf("Xiaomi", "Redmi Note 14 Pro 5G", "24090RA29I", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 446, "1220x2712", "malachite", "mt6878"),
            adf("Xiaomi", "Redmi Note 14 Pro+ 5G", "24115RA8EG", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 446, "1220x2712", "amethyst", "qcom"),
            adf("Xiaomi", "Redmi Note 14 Pro+ 5G", "24115RA8EI", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 446, "1220x2712", "amethyst", "qcom"),
            adf("Xiaomi", "Redmi Note 15 5G", "25098RA98G", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 388, "1080x2392", "kunzite", "qcom"),
            adf("Xiaomi", "Redmi Note 15 5G", "25098RA98I", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 388, "1080x2392", "kunzite", "qcom"),
            adf("Xiaomi", "Redmi Note 15 Pro 5G", "25080RABDG", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 447, "1280x2772", "lapis", "mt6878"),
            adf("Xiaomi", "Redmi Note 15 Pro 5G", "25080RABDI", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 447, "1280x2772", "lapis", "mt6878"),
            adf("Xiaomi", "Redmi Note 15 Pro+ 5G", "2510ERA8BG", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 447, "1280x2772", "flourite", "qcom"),
            adf("Xiaomi", "Redmi Note 15 Pro+ 5G", "2510ERA8BI", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 447, "1280x2772", "flourite", "qcom"),
            adf("Xiaomi", "Xiaomi 12", "2201123G", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 419, "1080x2400", "cupid", "qcom"),
            adf("Xiaomi", "Xiaomi 12 Pro", "2201122G", false, "13=TKQ1.221114.001,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250605.031.A3", 522, "1440x3200", "zeus", "qcom"),
            adf("Xiaomi", "Xiaomi 13", "2211133G", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 414, "1080x2400", "fuxi", "qcom"),
            adf("Xiaomi", "Xiaomi 13 Pro", "2210132G", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 522, "1440x3200", "nuwa", "qcom"),
            adf("Xiaomi", "Xiaomi 13T", "2306EPN60G", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "aristotle", "mt6896"),
            adf("Xiaomi", "Xiaomi 13T Pro", "23078PND5G", false, "13=TP1A.220624.014,14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005", 446, "1220x2712", "corot", "mt6985"),
            adf("Xiaomi", "Xiaomi 14", "23127PN0CG", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 460, "1200x2670", "houji", "qcom"),
            adf("Xiaomi", "Xiaomi 14 Ultra", "24030PN60G", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 522, "1440x3200", "aurora", "qcom"),
            adf("Xiaomi", "Xiaomi 14T", "2406APNFAG", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 446, "1220x2712", "degas", "mt6897"),
            adf("Xiaomi", "Xiaomi 14T Pro", "2407FPN8EG", false, "14=UP1A.231005.007,15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 446, "1220x2712", "rothko", "mt6989"),
            adf("Xiaomi", "Xiaomi 15", "24129PN74G", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 460, "1200x2670", "dada", "qcom"),
            adf("Xiaomi", "Xiaomi 15 Ultra", "25010PN30G", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 522, "1440x3200", "xuanyuan", "qcom"),
            adf("Xiaomi", "Xiaomi 15T", "25069PTEBG", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 447, "1280x2772", "goya", "mt6899"),
            adf("Xiaomi", "Xiaomi 15T Pro", "2506BPN68G", false, "15=AP3A.240905.015,16=BP2A.250805.005,17=BP3A.260705.003", 447, "1280x2772", "klimt", "mt6991"),
            adf("Xiaomi", "Xiaomi 17", "25113PN0EG", false, "16=BP2A.250805.005,17=BP3A.260705.003", 464, "1220x2656", "pudding", "qcom"),
            adf("Xiaomi", "Xiaomi 17 Ultra", "2512BPNDAG", false, "16=BP2A.250805.005,17=BP3A.260705.003", 416, "1200x2608", "nezha", "qcom"),
            adf("Xiaomi", "Redmi Note 13 5G", "2312DRAABG", false, "13=,14=,15=", 395, "1080x2400", "gold", "mt6833"),
            adf("Xiaomi", "Redmi Note 12 5G", "22111317G", false, "13=,14=,15=", 395, "1080x2400", "sunstone", "qcom"),
            adf("Xiaomi", "Redmi Note 12", "23021RAAEG", false, "13=,14=", 395, "1080x2400", "tapas", "qcom"),
            adf("Xiaomi", "Redmi 13", "24040RN64Y", false, "14=,15=,16=", 396, "1080x2460", "moon", "mt6768"),
            adf("Xiaomi", "Redmi 14C", "2411DRN47G", false, "14=,15=", 260, "720x1640", "lake", "mt6768"),
            adf("Xiaomi", "POCO X7", "24095PCADG", false, "15=,16=,17=", 446, "1220x2712", "malachite", "mt6878"),
            adf("Xiaomi", "POCO M6", "2404APC5FG", false, "14=,15=,16=", 396, "1080x2460", "moon", "mt6768"),
            adf("Xiaomi", "POCO M7 Pro 5G", "2409FPCC4G", false, "14=,15=,16=", 395, "1080x2400", "beryl", "mt6855"),
            adf("Lenovo", "Lenovo Tab P12", "TB370FU", true, "13=,14=", 273, "1840x2944", "TB370FU", "mt6877"),
            adf("Pixel", "Pixel Tablet", "Pixel Tablet", true, "13=,14=,15=,16=", 276, "1600x2560", "tangorpro", "gs201"),
            adf("Samsung", "Galaxy Tab A9+", "SM-X210", true, "13=,14=,15=", 206, "1200x1920", "gta9pwifi", "blair"),
            adf("Samsung", "Galaxy Tab S10 Ultra", "SM-X920", true, "14=,15=,16=", 239, "1848x2960", "gts10uwifi", "mt6989"),
            adf("Samsung", "Galaxy Tab S10+", "SM-X820", true, "14=,15=,16=", 266, "1752x2800", "gts10pwifi", "mt6989"),
            adf("Samsung", "Galaxy Tab S9", "SM-X710", true, "13=,14=,15=,16=", 274, "1600x2560", "gts9wifi", "kalama"),
            adf("Samsung", "Galaxy Tab S9+", "SM-X810", true, "13=,14=,15=,16=", 266, "1752x2800", "gts9pwifi", "kalama"),
            adf("Xiaomi", "Xiaomi Pad 6", "23043RP34G", true, "13=,14=", 309, "1800x2880", "pipa", "qcom"),
    };

    public static final Map<String, String[]> AOS_BUILDS = new LinkedHashMap<>();
    public static final Map<String, Integer> AOS_API = new LinkedHashMap<>();
    static {
        AOS_BUILDS.put("13", new String[]{"TP1A.220624.014", "TQ3A.230901.001"});
        AOS_BUILDS.put("14", new String[]{"UP1A.231005.007", "AP2A.240905.003"});
        AOS_BUILDS.put("15", new String[]{"AP3A.240905.015.A2", "BP1A.250305.019"});
        AOS_BUILDS.put("16", new String[]{"BP2A.250605.031", "BP2A.250805.005"});
        AOS_BUILDS.put("17", new String[]{"CP1A.260605.007", "CP31.260623.005"});
        AOS_API.put("13", 33); AOS_API.put("14", 34); AOS_API.put("15", 35);
        AOS_API.put("16", 36); AOS_API.put("17", 37);
    }

    /** Instagram maker string for a device (pool-verbatim). */
    public static String igMaker(ADevice dev) {
        switch (dev.brand) {
            case "Pixel": return "Google";
            case "Xiaomi":
                if (dev.name.startsWith("Redmi")) return "Xiaomi/Redmi";
                if (dev.name.startsWith("POCO")) return "Xiaomi/POCO";
                return "Xiaomi";
            case "Samsung": return "samsung";
            case "Motorola": return "motorola";
            case "Oppo": return "OPPO";
            case "Honor": return "HONOR";
            case "Tecno": return "TECNO";
            default: return dev.brand;
        }
    }

    /** Deterministic generic build for a version (first entry of the
     *  pool table; the pool picks randomly, a saved browser profile
     *  must be stable, so v1.3 always takes the first). */
    public static String genericBuild(ADevice dev, String osVer) {
        if ("Realme".equals(dev.brand) && "13".equals(osVer)) {
            return "SP1A.210812.016"; // verified on a real device
        }
        String[] builds = AOS_BUILDS.get(osVer);
        if (builds == null) builds = AOS_BUILDS.get("15");
        return builds[0];
    }

    /** The build a profile uses for a version: the device's observed
     *  build when the pool has one, else the generic table build. */
    public static String buildFor(ADevice dev, String osVer) {
        String b = dev.buildFor(osVer);
        return b != null ? b : genericBuild(dev, osVer);
    }

    /** A synthetic catalog entry built from the phone's real data
     *  (v1.12 "My Device" preset): its single Android version is the
     *  device's own release with no observed build attached, so
     *  buildFor() falls back to the generic build table for it. */
    public static ADevice myDevice(String brand, String name, String code, boolean tablet,
                                   String osVer, int dpi, String res, String codename,
                                   String chipset) {
        return new ADevice(brand, name, code, tablet, osVer + "=", dpi, res, codename, chipset);
    }
}
