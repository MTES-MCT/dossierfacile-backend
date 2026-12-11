package fr.dossierfacile.api.front.das.studentstatus;

public interface ApiParticulierClient {

    /**
     * Calls API Particulier in FranceConnect mode: the FranceConnect access token is the only credential,
     * API Particulier resolves the user's identity from it and queries the MESR.
     *
     * @throws FranceConnectTokenUnavailableException on 401 (token invalid or expired, code 51502)
     * @throws StudentUnknownToMesrException               on 404 (code 25003)
     * @throws NoAdmissionException                   on 200 without any admission
     * @throws DasStudentStatusTimeoutException          on 504 or when API Particulier does not answer in time
     * @throws ApiParticulierException                on any other status or network error
     */
    ApiParticulierAnswer fetchDasStudentStatus(String franceConnectAccessToken);
}
