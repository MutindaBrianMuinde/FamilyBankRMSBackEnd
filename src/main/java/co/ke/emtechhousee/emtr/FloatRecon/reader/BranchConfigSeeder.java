package co.ke.emtechhousee.emtr.FloatRecon.reader;

import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
import co.ke.emtechhousee.emtr.FloatRecon.model.BranchExtEntry;
import co.ke.emtechhousee.emtr.FloatRecon.repository.BranchConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Seeds the float_branch_config table with branch configurations.
 * 
 * NEW STRUCTURE (2024):
 * - Each branch has a branchCode (0, 1, 2, ...) that maps to core CSV files
 * - Branch codes are used as the primary key for matching core balances
 * - M-Pesa store codes (floatCode + EXT, superAgencyCode + EXT) are summed for reconciliation
 * 
 * Branch Code Mapping:
 *   0=HO, 1=Kiambu, 2=Githunguri, 3=Moi Ave, 4=Gatundu, 5=Thika, 6=Muranga, etc.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BranchConfigSeeder implements ApplicationRunner {

    private final BranchConfigRepository branchConfigRepository;
    private final ModuleTypeRepo moduleTypeRepo;

    @Override
    public void run(ApplicationArguments args) {
        // Find the Float recon module type (ID 58 for "Folat and Superagency Balance recon")
        ModuleType moduleType = moduleTypeRepo.findById(58L).orElse(null);
        
        if (moduleType == null) {
            log.warn("BranchConfigSeeder: Float module type (id=58) not found — skipping seed.");
            return;
        }

        // Check if configs already exist for this module
        if (!branchConfigRepository.findByModuleType_IdAndStatusTrue(moduleType.getId()).isEmpty()) {
            log.info("BranchConfigSeeder: branch configs already present for module={} — skipping seed.", moduleType.getModuleName());
            return;
        }

        log.info("BranchConfigSeeder: seeding branch configurations for module={} (id={})...", 
                moduleType.getModuleName(), moduleType.getId());

        List<BranchConfig> branches = new ArrayList<>();

        // Branch Code 0: HO (Head Office) - No M-Pesa stores
        branches.add(build(0, "HO", null, null, null, null, moduleType));

        // Branch Code 1: Kiambu - has float EXT
        branches.add(buildWithFloatExt(1, "KIAMBU", "325006", "Family Bank Kiambu",
                List.of(ext("325072", "Family Bank Kiambu EXT")),
                "337252", "Family Bank Super Agency Kiambu", moduleType));

        // Branch Code 2: Githunguri
        branches.add(build(2, "GITHUNGURI", "325025", "Family Bank Githunguri", 
                "337253", "Family Bank Super Agency Githunguri", moduleType));

        // Branch Code 3: Moi Ave (Sonalux)
        branches.add(build(3, "MOI AVE", "325008", "Family Bank Sonalux House", 
                "337227", "Family Bank Super Agency Moi Ave", moduleType));

        // Branch Code 4: Gatundu
        branches.add(build(4, "GATUNDU", "325027", "Family Bank Gatundu", 
                "337219", "Family Bank Super Agency Gatundu", moduleType));

        // Branch Code 5: Thika
        branches.add(build(5, "THIKA", "325003", "Family BankThika", 
                "337242", "Family Bank Super Agency Thika", moduleType));

        // Branch Code 6: Muranga
        branches.add(build(6, "MURANGA", "325001", "Family Bank Muranga", 
                "337233", "Family Bank Super Agency Muranga", moduleType));

        // Branch Code 7: Kangari
        branches.add(build(7, "KANGARI", "325023", "Family Bank Kangari", 
                "337246", "Family Bank Super Agency Kangari", moduleType));

        // Branch Code 8: Kiriaini
        branches.add(build(8, "KIRIAINI", "325020", "Family Bank Kiriaini", 
                "337239", "Family Bank Super Agency Kiriaini", moduleType));

        // Branch Code 9: Kangema
        branches.add(build(9, "KANGEMA", "325002", "Family Bank Kangema", 
                "337247", "Family Bank Super Agency Kangema", moduleType));

        // Branch Code 10: JKIA
        branches.add(build(10, "JKIA", "32164", "FAMILY BANK JKIA", 
                "32163", "FAMILY BANK JKIA Super Agency", moduleType));

        // Branch Code 11: Othaya
        branches.add(build(11, "OTHAYA", "325009", "Family Bank Othaya Branch", 
                "337215", "Family Bank Super Agency Othaya", moduleType));

        // Branch Code 12: Kenyatta Ave
        branches.add(build(12, "KENYATTA AVE", "325022", "Family Bank Pan African House", 
                "337204", "Family Bank Super Agency Kenyatta Ave.", moduleType));

        // Branch Code 14: Cargen - has float EXT
        branches.add(buildWithFloatExt(14, "CARGEN", "325031", "Family Bank Cargen House",
                List.of(ext("337291", "Family Bank Cargen EXT 1")),
                "337245", "Family Bank Super Agency Cargen", moduleType));

        // Branch Code 15: Laptrust House - has float EXT
        branches.add(buildWithFloatExt(15, "LAPTRUST HOUSE", "325081", "Family Bank Laptrust House",
                List.of(ext("337282", "Family Bank Laptrust EXT")),
                "325086", "Family bank laptrust house S.Agency", moduleType));

        // Branch Code 16: City Hall Annex
        branches.add(build(16, "CITY HALL ANNEX", "325090", "Family Bank City Hall Annex Branch", 
                "325091", "Family Bank City Hall Annex Branch Super Agency", moduleType));

        // Branch Code 17: Kasarani Nrb - has float EXT
        branches.add(buildWithFloatExt(17, "KASARANI NRB", "325079", "Family Bank Kasarani Nrb",
                List.of(ext("325085", "Family Bank Kasarani Mwiki")),
                "325080", "Family Bank Kasarani Nrb S.Agency", moduleType));

        // Branch Code 18: Nakuru - has float EXT
        branches.add(buildWithFloatExt(18, "NAKURU", "227844", "FAMILY BANK Nakuru",
                List.of(ext("325011", "Family Bank-Nakuru Finance")),
                "337232", "Family Bank Super Agency Nakuru", moduleType));

        // Branch Code 19: Njoro Hse
        branches.add(build(19, "NJORO HSE", "325010", "Family Bank Nakuru Njoro", 
                "337231", "Family Bank Super Agency Njoro hse", moduleType));

        // Branch Code 20: Kutus
        branches.add(build(20, "KUTUS", "32166", "FAMILY BANK KUTUS", 
                "32165", "FAMILY BANK KUTUS Super Agency", moduleType));

        // Branch Code 21: Dagoretti Corner
        branches.add(build(21, "DAGORETTI CORNER", "325060", "Family Bank Dagoretti Corner", 
                "337248", "Family Bank S.Agency Dagoretti Corner", moduleType));

        // Branch Code 22: Kericho
        branches.add(build(22, "KERICHO", "325059", "Family Bank Kericho", 
                "337263", "Family Bank Kericho S.Agency", moduleType));

        // Branch Code 23: Nyahururu - has both float and SA EXT
        branches.add(buildWithBothExt(23, "NYAHURURU", "325007", "Family Bank Nyahururu",
                List.of(ext("3010298", "Family Bank Nyahururu Retail")),
                "337229", "Family Bank Super Agency Nyahururu",
                List.of(ext("3010299", "Family Bank Nyahururu super agency")), moduleType));

        // Branch Code 24: Ruiru
        branches.add(build(24, "RUIRU", "325034", "Family Bank Ruiru", 
                "337243", "Family Bank Super Agency Ruiru", moduleType));

        // Branch Code 26: Nyamira
        branches.add(build(26, "NYAMIRA", "325046", "Family Bank Nyamira", 
                "337228", "Family Bank Super Agency Nyamira", moduleType));

        // Branch Code 27: Kisii
        branches.add(build(27, "KISII", "325019", "Family Bank Kisii", 
                "337238", "Family Bank Super Agency Kisii", moduleType));

        // Branch Code 28: Al-Imran Kisumu
        branches.add(build(28, "AL-IMRAN KISUMU", "325063", "Family Bank Kisumu Al Miran", 
                "337249", "Family Bank Al-Imran Kisumu S.Agency", moduleType));

        // Branch Code 29: Narok
        branches.add(build(29, "NAROK", "325073", "Family Bank Narok", 
                "337267", "Family Bank Narok S. Agency", moduleType));

        // Branch Code 30: Kangemi
        branches.add(build(30, "KANGEMI", "148597", "Family Bank Kangemi Retail", 
                "148598", "Family Bank Kangemi S.Agency", moduleType));

        // Branch Code 31: Industrial Area
        branches.add(build(31, "INDUSTRIAL AREA", "325052", "Family Bank Industrial Area", 
                "337244", "Family Bank Super Agency Industrial Area", moduleType));

        // Branch Code 32: Makongeni
        branches.add(build(32, "MAKONGENI", "325109", "Family Bank Makongeni", 
                "325110", "Family Bank Makongeni super agency", moduleType));

        // Branch Code 33: Donholm - has float EXT
        branches.add(buildWithFloatExt(33, "DONHOLM", "325038", "Family Bank Donholm",
                List.of(ext("2164494", "FAMILY BANK Ltd Donholm ext")),
                "337208", "Family Bank Super Agency Donholm", moduleType));

        // Branch Code 34: Utawala
        branches.add(build(34, "UTAWALA", "325104", "Family Bank Utawala", 
                "325106", "Family Bank Utawala super agency", moduleType));

        // Branch Code 35: Fourways Retail
        branches.add(build(35, "FOURWAYS RETAIL", "325033", "Family Bank Fourways Retail", 
                "337223", "Family Bank S.Agency Fourways Retail", moduleType));

        // Branch Code 37: Olkalou Town
        branches.add(build(37, "OLKALOU TOWN", "325076", "Family Bank Olkalau", 
                "337271", "Family Bank Olkalou Town S.Agency", moduleType));

        // Branch Code 39: Gateway Mall Machakos
        branches.add(build(39, "GATEWAY MALL MACHAKOS", "337278", "Family Bank Gateway Mall Machakos", 
                "337279", "Family Bank Gateway Mall Machakos Super Agency", moduleType));

        // Branch Code 41: Kariobangi
        branches.add(build(41, "KARIOBANGI", "325037", "Family Bank Kariobangi", 
                "337211", "Family Bank Super Agency Kariobangi", moduleType));

        // Branch Code 42: Gikomba Area 42 Nairobi
        branches.add(build(42, "GIKOMBA AREA 42 NAIROBI", "325067", "Family Bank Gikomba Area 42 Nairobi", 
                "325264", "Family Bank Gikomba Area 42 Nairobi Super Agency", moduleType));

        // Branch Code 43: Gikomba
        branches.add(build(43, "GIKOMBA", "325026", "Family Bank Gikomba", 
                "337207", "Family Bank Super Agency Gikomba", moduleType));

        // Branch Code 44: Kahawa West
        branches.add(build(44, "KAHAWA WEST", "337289", "Family Bank Kahawa West", 
                "337290", "Family Bank Kahawa WestSuper Agency", moduleType));

        // Branch Code 45: Githurai
        branches.add(build(45, "GITHURAI", "325024", "Family Bank Githurai", 
                "337206", "Family Bank Super Agency Githurai", moduleType));

        // Branch Code 46: Yaya (Kilimani) - has 2 float EXTs
        branches.add(buildWithFloatExt(46, "YAYA", "325087", "Family Bank Kilimani",
                List.of(ext("325050", "Family Bank Yaya Retail"),
                        ext("325041", "Family Bank Corporate Yaya")),
                "337240", "Family Bank Super Agency Yaya Corporate", moduleType));

        // Branch Code 47: Limuru
        branches.add(build(47, "LIMURU", "325015", "Family Bank Limuru", 
                "337234", "Family Bank Super Agency Limuru", moduleType));

        // Branch Code 48: Westlands Pamstech House
        branches.add(build(48, "WESTLANDS PAMSTECH HOUSE", "325061", "Family Bank Pamstech House Westlands", 
                "337260", "Family Bank Westlands Pamstech House S.Agency", moduleType));

        // Branch Code 49: Kagwe
        branches.add(build(49, "KAGWE", "325062", "Family Bank Kagwe", 
                "337251", "Family Bank Kagwe S.Agent", moduleType));

        // Branch Code 51: Banana
        branches.add(build(51, "BANANA", "325055", "Family Bank Banana", 
                "337255", "Family Bank S.Agency Banana", moduleType));

        // Branch Code 52: Ruaka
        branches.add(build(52, "RUAKA", "337280", "Family Bank Ruaka", 
                "337281", "Family Bank Ruaka super agency", moduleType));

        // Branch Code 53: Naivasha
        branches.add(build(53, "NAIVASHA", "325056", "Family Bank Naivasha", 
                "337212", "Family Bank Super Agency Naivasha", moduleType));

        // Branch Code 54: Chuka
        branches.add(build(54, "CHUKA", "325113", "Famly Bank Chuka", 
                "325114", "Famly Bank Chuka Super Agency", moduleType));

        // Branch Code 55: Nyeri
        branches.add(build(55, "NYERI", "325039", "Family Bank Nyeri", 
                "337214", "Family Bank Super Agency Nyeri", moduleType));

        // Branch Code 56: Karatina
        branches.add(build(56, "KARATINA", "325065", "Family Bank Karatina", 
                "337262", "Family Bank Karatina S.Agency", moduleType));

        // Branch Code 57: Kerugoya
        branches.add(build(57, "KERUGOYA", "325021", "Family Bank Kerugoya Branch", 
                "337205", "Family Bank Super Agency Kerugoya", moduleType));

        // Branch Code 58: Tom Mboya
        branches.add(build(58, "TOM MBOYA", "325044", "Family bank Tom Mboya", 
                "337226", "Family Bank S. Agency Tom Mboya", moduleType));

        // Branch Code 59: River Road
        branches.add(build(59, "RIVER ROAD", "325054", "Family Bank River Road", 
                "337257", "Family Bank S. Agency River road", moduleType));

        // Branch Code 61: Kayole - has float EXT
        branches.add(buildWithFloatExt(61, "KAYOLE", "325047", "Family Bank Kayole",
                List.of(ext("325098", "Family Bank Kayole EXT")),
                "337203", "Family Bank Super Agency Kayole", moduleType));

        // Branch Code 62: Nkubu
        branches.add(build(62, "NKUBU", "325058", "Family Bank Nkubu", 
                "337256", "Family Bank S. Agency Nkubu", moduleType));

        // Branch Code 63: Meru
        branches.add(build(63, "MERU", "325040", "Family Bank Meru", 
                "337209", "Family Bank Super Agency Meru", moduleType));

        // Branch Code 64: Fahari House Nanyuki
        branches.add(build(64, "FAHARI HOUSE NANYUKI", "337269", "Family Bank Family Bank Nanyuki", 
                "337270", "Family Bank Fahari House Nanyuki Super Agency", moduleType));

        // Branch Code 65: KTDA
        branches.add(build(65, "KTDA", "325017", "Family Bank KTDA Corporate", 
                "337236", "Family Bank Super Agency KTDA Corporate", moduleType));

        // Branch Code 66: Rongai
        branches.add(build(66, "RONGAI", "325074", "Family Bank Rongai Shopping Centre", 
                "337272", "Family Bank Limited Rongai Branch Super Agency", moduleType));

        // Branch Code 67: Kajiado
        branches.add(build(67, "KAJIADO", "325083", "Family Bank Kajiado", 
                "325084", "Family Bank Kajiado S.Agency", moduleType));

        // Branch Code 68: Fourways Corporate
        branches.add(build(68, "FOURWAYS CORPORATE", "325028", "Family Bank Fourways Corporate", 
                "337222", "Family Bank S.Agency Fourways Corporate", moduleType));

        // Branch Code 69: Ngara
        branches.add(build(69, "NGARA", "325051", "Family Bank Ngara", 
                "337213", "Family Bank Super Agency Ngara", moduleType));

        // Branch Code 70: Isiolo
        branches.add(build(70, "ISIOLO", "2172421", "Family Bank Isiolo", 
                "2172423", "Family Bank Isiolo Super Agency", moduleType));

        // Branch Code 71: Kitengela
        branches.add(build(71, "KITENGELA", "325049", "Family Bank Kitengela", 
                "337220", "Family Bank Super Agency Kitengela", moduleType));

        // Branch Code 72: Kitui
        branches.add(build(72, "KITUI", "337259", "Family Bank Kitui", 
                "337258", "Family Bank S.Agent Kitui", moduleType));

        // Branch Code 73: Machakos
        branches.add(build(73, "MACHAKOS", "325014", "Family Bank Machakos Branch", 
                "337230", "Family Bank Super Agency Machakos", moduleType));

        // Branch Code 74: Migori
        branches.add(build(74, "MIGORI", "325105", "Family Bank Migori", 
                "325103", "Family Bank Migori Super Agency", moduleType));

        // Branch Code 75: Embu
        branches.add(build(75, "EMBU", "325029", "Family Bank Embu", 
                "337254", "Family Bank Super Agency Embu", moduleType));

        // Branch Code 76: Mwea
        branches.add(build(76, "MWEA", "325099", "Family Bank Mwea", 
                "325097", "Family Bank Mwea Super Agency", moduleType));

        // Branch Code 77: Bungoma
        branches.add(build(77, "BUNGOMA", "325032", "Family Bank Bungoma", 
                "337210", "Familly Bank Super Agency Bungoma", moduleType));

        // Branch Code 78: Kakamega
        branches.add(build(78, "KAKAMEGA", "325042", "Family Bank Kakamega", 
                "337224", "Family Bank Super Agency Kakamega", moduleType));

        // Branch Code 79: Busia
        branches.add(build(79, "BUSIA", "325036", "Family Bank Busia", 
                "337221", "Family Bank Super Agency Busia", moduleType));

        // Branch Code 81: Mumias
        branches.add(build(81, "MUMIAS", "325066", "Family Bank Musanda Road Mumius", 
                "337265", "Family Bank Mumias S-Agency", moduleType));

        // Branch Code 82: Uganda Road, Eldoret
        branches.add(build(82, "UGANDA ROAD, ELDORET", "325070", "Family Bank Eldoret Uganda Road Eldoret", 
                "337266", "Family Bank Uganda Road Opp Posta Eldoret S. Agency", moduleType));

        // Branch Code 83: Molo
        branches.add(build(83, "MOLO", "325013", "Family Bank Molo", 
                "337217", "Family Bank Super Agency Molo", moduleType));

        // Branch Code 84: Bomet
        branches.add(build(84, "BOMET", "325088", "Family Bank Bomet", 
                "325089", "Family Bank Bomet Super Agency", moduleType));

        // Branch Code 85: Eldoret - has both float and SA EXT
        branches.add(buildWithBothExt(85, "ELDORET", "325030", "Family Bank Eldoret",
                List.of(ext("325111", "Family Bank Eldoret ext")),
                "337218", "Family Bank Super Agency Eldoret",
                List.of(ext("325112", "Family Bank Eldoret Super Agency ext")), moduleType));

        // Branch Code 86: Maua
        branches.add(build(86, "MAUA", "337287", "Family Bank Maua", 
                "337288", "Family Bank Maua Super Agency", moduleType));

        // Branch Code 87: Litein
        branches.add(build(87, "LITEIN", "325082", "Family Bank Litein Branch", 
                "325043", "Family Bank Litein Branch Super Agency", moduleType));

        // Branch Code 88: Wote
        branches.add(build(88, "WOTE", "337285", "Family Bank Wote", 
                "337286", "Family Bank Wote Super Agency", moduleType));

        // Branch Code 89: Bamburi
        branches.add(build(89, "BAMBURI", "325107", "Family bank Bamburi", 
                "325108", "Family Bank Bamburi super agency", moduleType));

        // Branch Code 90: Kongowea
        branches.add(build(90, "KONGOWEA", "3010252", "Family Bank Kongowea Retail", 
                "3010253", "Family Bank Kongowea super agency", moduleType));

        // Branch Code 91: Ukunda
        branches.add(build(91, "UKUNDA", "325094", "Family Bank Ukunda", 
                "325095", "Family Bank Ukunda Super Agency", moduleType));

        // Branch Code 92: Digo Road, Mombasa
        branches.add(build(92, "DIGO ROAD, MOMBASA", "325069", "Family Bank Digo Rd Mombasa", 
                "337268", "Family Bank Digo Road Mombasa Super Agency", moduleType));

        // Branch Code 93: Kitale
        branches.add(build(93, "KITALE", "325004", "Family Bank Kitale", 
                "337201", "Family Bank Super Agency Kitale", moduleType));

        // Branch Code 94: Mtwapa
        branches.add(build(94, "MTWAPA", "325068", "Family Bank Mtwapa Branch", 
                "337264", "Family Bank Mtwapa Branch Super Agency", moduleType));

        // Branch Code 95: Nkurumah (Mombasa)
        branches.add(build(95, "NKURUMAH", "325012", "Family Bank Mombasa", 
                "337225", "Family Bank Super Agency Nkurumah", moduleType));

        // Branch Code 97: Kapsabet
        branches.add(build(97, "KAPSABET", "325005", "Family Bank Kapsabet", 
                "337202", "Family Bank Super Agency Kapsabet", moduleType));

        // Branch Code 98: Malindi
        branches.add(build(98, "MALINDI", "325093", "Family Bank Malindi", 
                "325092", "Family Bank Malindi Super Agency", moduleType));

        // Branch Code 100: Nyali
        branches.add(build(100, "NYALI", "3010255", "Family Bank Nyali Retail", 
                "3010256", "Family Bank Nyali Super agency", moduleType));

        // Branch Code 102: Kikuyu
        branches.add(build(102, "KIKUYU", "325064", "Family Bank Kikuyu", 
                "337261", "Family Bank Kikuyu S.Agency", moduleType));

        // Branch Code 103: Kilifi
        branches.add(build(103, "KILIFI", "2786573", "Family Bank Kilifi Retail", 
                "2786575", "Family Bank Kilifi Super Agency", moduleType));

        branchConfigRepository.saveAll(branches);
        log.info("BranchConfigSeeder: {} branch configs seeded successfully.", branches.size());
    }

    // ── Build helpers ─────────────────────────────────────────────────────

    /** Simple branch with no EXT entries on either side. */
    private BranchConfig build(Integer branchCode, String branchName,
                               String floatCode, String floatMpesaName,
                               String superCode, String superMpesaName,
                               ModuleType moduleType) {
        return BranchConfig.builder()
                .branchCode(branchCode)
                .branchName(branchName)
                .floatCode(floatCode)
                .floatMpesaName(floatMpesaName)
                .superAgencyCode(superCode != null ? superCode : "")
                .superAgencyMpesaName(superMpesaName)
                .floatExtEntries(new HashSet<>())
                .superAgencyExtEntries(new HashSet<>())
                .moduleType(moduleType)
                .status(true)
                .createdBy("SYSTEM")
                .build();
    }

    /** Branch with one or more float-side EXT codes. */
    private BranchConfig buildWithFloatExt(Integer branchCode, String branchName,
                                           String floatCode, String floatMpesaName,
                                           List<BranchExtEntry> floatExts,
                                           String superCode, String superMpesaName,
                                           ModuleType moduleType) {
        return BranchConfig.builder()
                .branchCode(branchCode)
                .branchName(branchName)
                .floatCode(floatCode)
                .floatMpesaName(floatMpesaName)
                .superAgencyCode(superCode != null ? superCode : "")
                .superAgencyMpesaName(superMpesaName)
                .floatExtEntries(new HashSet<>(floatExts))
                .superAgencyExtEntries(new HashSet<>())
                .moduleType(moduleType)
                .status(true)
                .createdBy("SYSTEM")
                .build();
    }

    /** Branch with one or more super-agency-side EXT codes. */
    private BranchConfig buildWithSuperExt(Integer branchCode, String branchName,
                                           String floatCode, String floatMpesaName,
                                           String superCode, String superMpesaName,
                                           List<BranchExtEntry> superExts,
                                           ModuleType moduleType) {
        return BranchConfig.builder()
                .branchCode(branchCode)
                .branchName(branchName)
                .floatCode(floatCode)
                .floatMpesaName(floatMpesaName)
                .superAgencyCode(superCode != null ? superCode : "")
                .superAgencyMpesaName(superMpesaName)
                .floatExtEntries(new HashSet<>())
                .superAgencyExtEntries(new HashSet<>(superExts))
                .moduleType(moduleType)
                .status(true)
                .createdBy("SYSTEM")
                .build();
    }

    /** Branch with EXT entries on both sides. */
    private BranchConfig buildWithBothExt(Integer branchCode, String branchName,
                                          String floatCode, String floatMpesaName,
                                          List<BranchExtEntry> floatExts,
                                          String superCode, String superMpesaName,
                                          List<BranchExtEntry> superExts,
                                          ModuleType moduleType) {
        return BranchConfig.builder()
                .branchCode(branchCode)
                .branchName(branchName)
                .floatCode(floatCode)
                .floatMpesaName(floatMpesaName)
                .superAgencyCode(superCode != null ? superCode : "")
                .superAgencyMpesaName(superMpesaName)
                .floatExtEntries(new HashSet<>(floatExts))
                .superAgencyExtEntries(new HashSet<>(superExts))
                .moduleType(moduleType)
                .status(true)
                .createdBy("SYSTEM")
                .build();
    }

    /** Convenience factory for a BranchExtEntry. */
    private BranchExtEntry ext(String code, String name) {
        return BranchExtEntry.builder().extCode(code).extMpesaName(name).build();
    }
}
