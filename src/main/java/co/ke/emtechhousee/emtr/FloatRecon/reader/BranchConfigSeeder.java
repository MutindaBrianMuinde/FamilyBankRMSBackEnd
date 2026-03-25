package co.ke.emtechhousee.emtr.FloatRecon.reader;

import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
import co.ke.emtechhousee.emtr.FloatRecon.repository.BranchConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Seeds the float_branch_config table with all known branch configurations
 * on application startup. Skips seeding if records already exist to avoid
 * duplicate entries on subsequent restarts.
 *
 * Each row carries:
 *   branchName          – logical branch name used in the core Excel
 *   floatCode           – M-Pesa store code for the retail / float account
 *   floatMpesaName      – M-Pesa store name for the retail / float account
 *   superAgencyCode     – M-Pesa store code for the super-agency account
 *   superAgencyMpesaName– M-Pesa store name for the super-agency account
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BranchConfigSeeder implements ApplicationRunner {

    private final BranchConfigRepository branchConfigRepository;
    private final ModuleTypeRepo          moduleTypeRepo;

    @Override
    public void run(ApplicationArguments args) {
        if (branchConfigRepository.count() > 0) {
            log.info("BranchConfigSeeder: branch configs already present — skipping seed.");
            return;
        }

        ModuleType moduleType = moduleTypeRepo.findById(1L).orElse(null);
        if (moduleType == null) {
            log.warn("BranchConfigSeeder: ModuleType with id=1 not found — skipping seed.");
            return;
        }

        log.info("BranchConfigSeeder: seeding branch configurations for module '{}'...", moduleType.getModuleName());

        // build(branchName, floatCode, floatMpesaName, extCode, extMpesaName, superAgencyCode, superAgencyMpesaName, moduleType)
        List<BranchConfig> branches = List.of(
            build("KIAMBU",              "325006", "Family Bank Kiambu",                        "325072", "Family Bank Kiambu EXT",                    "337252", "Family Bank Super Agency Kiambu",             moduleType),
            build("GITHUNGURI",          "325025", "Family Bank Githunguri",                    "",       "",                                          "337253", "Family Bank Super Agency Githunguri",          moduleType),
            build("SONALUX",             "325008", "Family Bank Sonalux House",                 "",       "",                                          "", "",             moduleType),
            build("GATUNDU",             "325027", "Family Bank Gatundu",                       "",       "",                                          "337219", "Family Bank Super Agency Gatundu",             moduleType),
            build("THIKA",               "325003", "Family BankThika",                          "",       "",                                          "337242", "Family Bank Super Agency Thika",               moduleType),
            build("MURANGA",             "325001", "Family Bank Muranga",                       "",       "",                                          "337233", "Family Bank Super Agency Muranga",             moduleType),
            build("KANGARI",             "325023", "Family Bank Kangari",                       "",       "",                                          "337246", "Family Bank Super Agency Kangari",             moduleType),
            build("KIRIAINI",            "325020", "Family Bank Kiriaini",                      "",       "",                                          "337239", "Family Bank Super Agency Kiriaini",            moduleType),
            build("KANGEMA",             "325002", "Family Bank Kangema",                       "",       "",                                          "337247", "Family Bank Super Agency Kangema",             moduleType),
            build("JKIA BRANCH",         "32164",  "FAMILY BANK JKIA",                         "",       "",                                          "32163",  "FAMILY BANK JKIA Super Agency",                moduleType),
            build("OTHAYA",              "325009", "Family Bank Othaya Branch",                 "",       "",                                          "337215", "Family Bank Super Agency Othaya",              moduleType),
            build("KENYATTA AVE",        "325022", "Family Bank Pan African House",             "",       "",                                          "337204", "Family Bank Super Agency Kenyatta Ave.",        moduleType),
            build("CARGEN",              "325031", "Family Bank Cargen House",                  "337291", "Family Bank Cargen EXT 1",                  "337245", "Family Bank Super Agency Cargen",              moduleType),
            build("LAPTRUST",            "325081", "Family Bank Laptrust House",                "337282",       "Family Bank Laptrust EXT",                                          "325086", "Family bank laptrust house S.Agency",                     moduleType),
            build("CITY HALL",           "325090", "Family Bank City Hall Annex Branch",        "",       "",                                          "325091", "Family Bank City Hall Annex Branch Super Agency", moduleType),
            build("KASARANI",            "325079", "Family Bank Kasarani Nrb",                  "325085", "Family Bank Kasarani Mwiki",                "325080", "Family Bank Kasarani Nrb S.Agency",            moduleType),
            build("NAKURU-MARKET BRANCH","325010", "Family Bank Nakuru Njoro",                       "",       "",                                          "337231", "Family Bank Super Agency Njoro hse",              moduleType),
            build("NAKURU FINANCE",      "325011", "Family Bank-Nakuru Finance",               "227844",       "FAMILY BANK Nakuru",                                          "337232", "Family Bank Super Agency Nakuru",           moduleType),
            build("KUTUS",               "32166",  "FAMILY BANK KUTUS",                        "",       "",                                          "32165",  "FAMILY BANK KUTUS Super Agency",               moduleType),
            build("DAGORETTI",           "325060", "Family Bank Dagoretti Corner",              "",       "",                                          "337248", "Family Bank S.Agency Dagoretti Corner",        moduleType),
            build("KERICHO",             "325059", "Family Bank Kericho",                      "",       "",                                          "337263", "Family Bank Kericho S.Agency",                 moduleType),
            build("NYAHURURU",           "325007", "Family Bank Nyahururu",                    "3010298",       "Family Bank Nyahururu Retail",                                          "337229", "Family Bank Super Agency Nyahururu",           moduleType),
            build("RUIRU",               "325034", "Family Bank Ruiru",                        "",       "",                                          "337243", "Family Bank Super Agency Ruiru",               moduleType),
            build("NYAMIRA",             "325046", "Family Bank Nyamira",                      "",       "",                                          "337228", "Family Bank Super Agency Nyamira",             moduleType),
            build("KISII BRANCH",        "325019", "Family Bank Kisii",                        "",       "",                                          "337238", "Family Bank Super Agency Kisii",               moduleType),
            build("KISUMU",              "325063", "Family Bank Kisumu Al Miran",              "",       "",                                          "337249", "Family Bank Al-Imran Kisumu S.Agency",         moduleType),
            build("NAROK",               "325073", "Family Bank Narok",                        "",       "",                                          "337267", "Family Bank Narok S. Agency",                  moduleType),
            build("KANGEMI",             "148597", "Family Bank Kangemi Retail",               "",       "",                                          "148598", "Family Bank Kangemi S.Agency",                 moduleType),
            build("INDUSTRIAL AREA",     "325052", "Family Bank Industrial Area",              "",       "",                                          "337244", "Family Bank Super Agency Industrial Area",     moduleType),
            build("MAKONGENI",           "325109", "Family Bank Makongeni",                    "",       "",                                          "325110", "Family Bank Makongeni super agency",           moduleType),
            build("DONHOLM",             "325038", "Family Bank Donholm",                      "2164494","FAMILY BANK Ltd Donholm ext",               "337208", "Family Bank Super Agency Donholm",             moduleType),
            build("UTAWALA",             "325104", "Family Bank Utawala",                      "",       "",                                          "325106", "Family Bank Utawala super agency",             moduleType),
            build("FOURWAYS RETAIL",     "325033", "Family Bank Fourways Retail",              "",       "",                                          "337223", "Family Bank S.Agency Fourways Retail",         moduleType),
            build("MLOLONGO",            "337283", "Family Bank Mlolongo",                     "",       "",                                          "",       "",                                             moduleType),
            build("OL-KALOU",            "325076", "Family Bank Olkalau",                      "",       "",                                          "337271", "Family Bank Olkalou Town S.Agency",            moduleType),
            build("RONALD NGALA",        "325057", "Family Bank Ronald Ngala",                 "",       "",                                          "",       "",                                             moduleType),
            build("GATEWAY",             "337278", "Family Bank Gateway Mall Machakos",        "",       "",                                          "337279", "Family Bank Gateway Mall Machakos Super Agency", moduleType),
            build("KARIOBANGI",          "325037", "Family Bank Kariobangi",                   "",       "",                                          "337211", "Family Bank Super Agency Kariobangi",          moduleType),
            build("GIKOMBA AREA 42",     "325067", "Family Bank Gikomba Area 42 Nairobi",      "",       "",                                          "325264", "Family Bank Gikomba Area 42 Nairobi Super Agency", moduleType),
            build("GIKOMBA",             "325026", "Family Bank Gikomba",                      "",       "",                                          "337207", "Family Bank Super Agency Gikomba",             moduleType),
            build("KAHAWA WEST",         "337289", "Family Bank Kahawa West",                  "",       "",                                          "337290", "Family Bank Kahawa WestSuper Agency",          moduleType),
            build("GITHURAI",            "325024", "Family Bank Githurai",                     "",       "",                                          "337206", "Family Bank Super Agency Githurai",            moduleType),
            build("KILIMANI",            "325087", "Family Bank Kilimani",                     "",       "",                                          "337240", "Family Bank Super Agency Yaya Corporate",      moduleType),
            build("FBL RETAIL",          "325050", "Family Bank Yaya Retail",                  "",       "",                                          "337235", "Family Bank Super Agency KTDA retail",         moduleType),
            build("FBL CORPORATE",       "325041", "Family Bank Corporate Yaya",               "",       "",                                          "337234", "Family Bank Super Agency Limuru",              moduleType),
            build("LIMURU",              "325015", "Family Bank Limuru",                       "",       "",                                          "337234", "Family Bank Super Agency Limuru",              moduleType),
            build("WESTLANDS",           "325061", "Family Bank Pamstech House Westlands",     "",       "",                                          "337260", "Family Bank Westlands Pamstech House S.Agency",moduleType),
            build("KAGWE",               "325062", "Family Bank Kagwe",                        "",       "",                                          "337251", "Family Bank Kagwe S.Agent",                    moduleType),
            build("BANANA",              "325055", "Family Bank Banana",                       "",       "",                                          "337255", "Family Bank S.Agency Banana",                  moduleType),
            build("RUAKA",               "337280", "Family Bank Ruaka",                        "",       "",                                          "337281", "Family Bank Ruaka super agency",               moduleType),
            build("NAIVASHA",            "325056", "Family Bank Naivasha",                     "",       "",                                          "337212", "Family Bank Super Agency Naivasha",            moduleType),
            build("CHUKA",               "325113", "Famly Bank Chuka",                         "",       "",                                          "325114", "Famly Bank Chuka Super Agency",                moduleType),
            build("NYERI",               "325039", "Family Bank Nyeri",                        "",       "",                                          "337214", "Family Bank Super Agency Nyeri",               moduleType),
            build("KARATINA",            "325065", "Family Bank Karatina",                     "",       "",                                          "337262", "Family Bank Karatina S.Agency",                moduleType),
            build("KERUGOYA",            "325021", "Family Bank Kerugoya Branch",              "",       "",                                          "337205", "Family Bank Super Agency Kerugoya",            moduleType),
            build("TOM MBOYA",           "325044", "Family bank Tom Mboya",                    "",       "",                                          "337226", "Family Bank S. Agency Tom Mboya",              moduleType),
            build("RIVER ROAD",          "325054", "Family Bank River Road",                   "",       "",                                          "337257", "Family Bank S. Agency River road",             moduleType),
            build("KAYOLE",              "325047", "Family Bank Kayole",                       "325098", "Family Bank Kayole EXT",                    "337203", "Family Bank Super Agency Kayole",              moduleType),
            build("NKUBU",               "325058", "Family Bank Nkubu",                        "",       "",                                          "337256", "Family Bank S. Agency Nkubu",                  moduleType),
            build("MERU",                "325040", "Family Bank Meru",                         "",       "",                                          "337209", "Family Bank Super Agency Meru",                moduleType),
            build("NANYUKI",             "325017", "Family Bank KTDA Corporate",               "",       "",                                          "337270", "Family Bank Fahari House Nanyuki Super Agency",moduleType),
            build("KTDA CORP",           "325017", "Family Bank KTDA Corporate",               "325017",       "Family Bank KTDA Corporate",                                          "337236", "Family Bank Super Agency KTDA Corporate",      moduleType),
            build("RONGAI",              "325074", "Family Bank Rongai Shopping Centre",       "",       "",                                          "337272", "Family Bank Limited Rongai Branch Super Agency",moduleType),
            build("KAJIADO",             "325083", "Family Bank Kajiado",                      "",       "",                                          "325084", "Family Bank Kajiado S.Agency",                 moduleType),
            build("FOURWAYS CORP",       "325028", "Family Bank Fourways Corporate",           "",       "",                                          "337222", "Family Bank S.Agency Fourways Corporate",      moduleType),
            build("NGARA",               "325051", "Family Bank Ngara",                        "",       "",                                          "337213", "Family Bank Super Agency Ngara",               moduleType),
            build("ISIOLO",              "2172421","Family Bank Isiolo",                       "",       "",                                          "2172423","Family Bank Isiolo Super Agency",              moduleType),
            build("KITENGELA",           "325049", "Family Bank Kitengela",                    "",       "",                                          "337220", "Family Bank Super Agency Kitengela",           moduleType),
            build("KITUI",               "337259", "Family Bank Kitui",                        "",       "",                                          "337258", "Family Bank S.Agent Kitui",                    moduleType),
            build("MACHAKOS",            "325014", "Family Bank Machakos Branch",              "",       "",                                          "337230", "Family Bank Super Agency Machakos",            moduleType),
            build("MIGORI",              "325105", "Family Bank Migori",                       "",       "",                                          "325103", "Family Bank Migori Super Agency",              moduleType),
            build("EMBU",                "325029", "Family Bank Embu",                         "",       "",                                          "337254", "Family Bank Super Agency Embu",                moduleType),
            build("MWEA",                "325099", "Family Bank Mwea",                         "",       "",                                          "325097", "Family Bank Mwea Super Agency",                moduleType),
            build("BUNGOMA",             "325032", "Family Bank Bungoma",                      "",       "",                                          "337210", "Familly Bank Super Agency Bungoma",            moduleType),
            build("KAKAMEGA",            "325042", "Family Bank Kakamega",                     "",       "",                                          "337224", "Family Bank Super Agency Kakamega",            moduleType),
            build("BUSIA",               "325036", "Family Bank Busia",                        "",       "",                                          "337221", "Family Bank Super Agency Busia",               moduleType),
            build("MUMIAS",              "325066", "Family Bank Musanda Road Mumius",          "",       "",                                          "337265", "Family Bank Mumias S-Agency",                  moduleType),
            build("ELDORET UGANDA RD",   "325070", "Family Bank Eldoret Uganda Road Eldoret",  "",       "",                                          "337266", "Family Bank Uganda Road Opp Posta Eldoret S. Agency", moduleType),
            build("MOLO",                "325013", "Family Bank Molo",                         "",       "",                                          "337217", "Family Bank Super Agency Molo",                moduleType),
            build("BOMET",               "325088", "Family Bank Bomet",                        "",       "",                                          "325089", "Family Bank Bomet Super Agency",               moduleType),
            build("ELDORET",             "325030", "Family Bank Eldoret",                      "325111", "Family Bank Eldoret ext",                   "337218", "Family Bank Super Agency Eldoret",             moduleType),
            build("ELDORET EXT",         "325111", "Family Bank Eldoret ext",                  "",       "",                                          "325112", "Family Bank Eldoret Super Agency ext",         moduleType),
            build("MAUA",                "337287", "Family Bank Maua",                         "",       "",                                          "337288", "Family Bank Maua Super Agency",                moduleType),
            build("LITEIN",              "325082", "Family Bank Litein Branch",                "",       "",                                          "325043", "Family Bank Litein Branch Super Agency",       moduleType),
            build("WOTE",                "337285", "Family Bank Wote",                         "",       "",                                          "337286", "Family Bank Wote Super Agency",                moduleType),
            build("BAMBURI",             "325107", "Family bank Bamburi",                      "",       "",                                          "325108", "Family Bank Bamburi super agency",             moduleType),
            build("KONGOWEA",            "3010252","Family Bank Kongowea Retail",             "",       "",                                           "3010253","Family Bank Kongowea super agency",            moduleType),
            build("UKUNDA",              "325094", "Family Bank Ukunda",                       "",       "",                                          "325095", "Family Bank Ukunda Super Agency",              moduleType),
            build("DIGO",                "325069", "Family Bank Digo Rd Mombasa",              "",       "",                                          "337268", "Family Bank Digo Road Mombasa Super Agency",   moduleType),
            build("KITALE",              "325004", "Family Bank Kitale",                       "",       "",                                          "337201", "Family Bank Super Agency Kitale",              moduleType),
            build("MTWAPA",              "325068", "Family Bank Mtwapa Branch",                "",       "",                                          "337264", "Family Bank Mtwapa Branch Super Agency",       moduleType),
            build("MOMBASA",             "325012", "Family Bank Mombasa",                      "",       "",                                          "337225", "Family Bank Super Agency Nkurumah",            moduleType),
            build("MOMBASA KENYATTA AVE","325035", "Family Bank Mombasa Kenyatta Avenue",      "",       "",                                          "",       "",                                             moduleType),
            build("KAPSABET",            "325005", "Family Bank Kapsabet",                     "",       "",                                          "337202", "Family Bank Super Agency Kapsabet",            moduleType),
            build("MALINDI",             "325093", "Family Bank Malindi",                      "",       "",                                          "325092", "Family Bank Malindi Super Agency",             moduleType),
            build("EASTLEIGH",           "2083094","Family Bank Eastleigh Branch",             "",       "",                                          "",       "",                                             moduleType),
            build("NYALI",               "3010255","Family Bank Nyali Retail",                "",       "",                                           "3010256","Family Bank Nyali Super agency",               moduleType),
            build("WANGIGE BRANCH",      "2083063","FAMILY BANK WANGIGE",                     "",       "",                                          "",       "",                                             moduleType),
            build("KIKUYU",              "325064", "Family Bank Kikuyu",                       "",       "",                                          "337261", "Family Bank Kikuyu S.Agency",                  moduleType),
            build("KILIFI",              "2786573","Family Bank Kilifi Retail",               "",       "",                                           "2786575","Family Bank Kilifi Super Agency",              moduleType)
        );

        branchConfigRepository.saveAll(branches);
        log.info("BranchConfigSeeder: {} branch configs seeded successfully.", branches.size());
    }

    private BranchConfig build(String branchName,
                               String floatCode,       String floatMpesaName,
                               String extCode,         String extMpesaName,
                               String superAgencyCode, String superAgencyMpesaName,
                               ModuleType moduleType) {
        return BranchConfig.builder()
                .branchName(branchName)
                .floatCode(floatCode)
                .floatMpesaName(floatMpesaName)
                .extCode(extCode != null && !extCode.isBlank() ? extCode : null)
                .extMpesaName(extMpesaName != null && !extMpesaName.isBlank() ? extMpesaName : null)
                .superAgencyCode(superAgencyCode != null ? superAgencyCode : "")
                .superAgencyMpesaName(superAgencyMpesaName)
                .moduleType(moduleType)
                .status(true)
                .createdBy("SYSTEM")
                .build();
    }
}
