package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ApiParticulierAnswerDescriberTest {

    private static final String FULL_ANSWER = """
            {"data":{"identite":{"nom_naissance":"Martin","prenom":"Jacques","date_naissance":"2004-01-01"},
            "admissions":[{"date_debut":"2024-09-01","date_fin":"2025-08-31","est_inscrit":true,
            "regime_formation":{"libelle":"formation initiale","code":"RF1"},"code_cog_insee_commune":"75056",
            "etablissement_etudes":{"uai":"0751717J","nom":"Université Paris Cité"}},
            {"date_debut":"2025-09-01","date_fin":null,"est_inscrit":null}]},"links":{},"meta":{}}""";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String describe(String json) throws Exception {
        return ApiParticulierAnswerDescriber.describe(objectMapper.readTree(json));
    }

    private static String shapeHash(String line) {
        Matcher matcher = Pattern.compile("shapeHash=(\\w+)").matcher(line);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    @Test
    void describesTheShapeWithoutAnyIdentityOrEstablishmentValue() throws Exception {
        String line = describe(FULL_ANSWER);

        assertThat(line).startsWith("API Particulier answer status=200 shapeHash=")
                .contains("data.identite.nom_naissance:string", "data.identite.date_naissance:string",
                        "data.admissions:array", "data.admissions[].est_inscrit:boolean|null",
                        "data.admissions[].date_fin:null|string", "data.admissions[].regime_formation.code:string",
                        "links:object")
                .contains("sizes=[data.admissions:2]")
                .doesNotContain("Martin", "Jacques", "2004-01-01", "0751717J", "Paris", "75056", "formation initiale");
    }

    @Test
    void writesAdmissionDatesAndRegimeCodeInClear() throws Exception {
        assertThat(describe(FULL_ANSWER)).endsWith(
                "admissions=[{start=2024-09-01 end=2025-08-31 regime=RF1}, {start=2025-09-01 end=null regime=-}]");
    }

    @Test
    void sameShapeGivesTheSameHashWhateverTheValuesAndTheAdmissionCount() throws Exception {
        String one = describe("""
                {"data":{"admissions":[{"date_debut":"2024-09-01","est_inscrit":true}]}}""");
        String two = describe("""
                {"data":{"admissions":[{"date_debut":"2020-01-01","est_inscrit":false},{"date_debut":"2021-01-01","est_inscrit":true}]}}""");
        String missingField = describe("""
                {"data":{"admissions":[{"date_debut":"2024-09-01"}]}}""");

        assertThat(shapeHash(one)).isEqualTo(shapeHash(two)).isNotEqualTo(shapeHash(missingField));
    }

    @Test
    void emptyAdmissions() throws Exception {
        String line = describe("{\"data\":{\"admissions\":[]},\"links\":{},\"meta\":{}}");

        assertThat(line).contains("shape=[data:object, data.admissions:array, links:object, meta:object]")
                .contains("sizes=[data.admissions:0]")
                .endsWith("admissions=[]");
    }

    @Test
    void masksFieldNamesAndUnusualValues() throws Exception {
        String line = describe("""
                {"data":{"by_ine":{"123456789AB":{}},"admissions":[{"date_debut":"le premier septembre, voir jean@example.org"}]}}""");

        assertThat(line).contains("data.by_ine.[number]AB:object")
                .contains("start=[masked]")
                .doesNotContain("123456789", "jean");
    }

    @Test
    void capsThePathList() throws Exception {
        StringBuilder json = new StringBuilder("{");
        for (int i = 0; i < ApiParticulierAnswerDescriber.MAX_PATHS + 5; i++) {
            json.append(i == 0 ? "" : ",").append("\"f").append(i).append("\":1");
        }
        JsonNode root = objectMapper.readTree(json.append("}").toString());

        assertThat(ApiParticulierAnswerDescriber.describe(root)).contains("truncatedPaths=5");
    }

    @Test
    void unreadableAnswerKeepsNoExcerpt() {
        String line = ApiParticulierAnswerDescriber.describeUnreadable("application/json", "{\"data\":{\"identite\":{\"nom\":\"Mart");

        assertThat(line).isEqualTo("API Particulier answer status=200 unreadable=true contentType=\"application/json\" length=32");
    }
}
