# « Statut étudiant à la source » (DAS MESR)

Récupération du statut étudiant d'un locataire FranceConnecté auprès du ministère de l'Enseignement supérieur et de
la Recherche (MESR) via API Particulier. Le résultat est stocké chiffré en base, sur le document
PROFESSIONAL / STUDENT, et le pdf-generator le rend en « Relevé de statut étudiant » en tête du PDF du document.

Périmètre : dossier seul (`ALONE`), locataire FranceConnecté qui remplit son propre dossier (pas `THIRD_PARTY`),
document relu par un opérateur. Hors périmètre : garant, couple/colocation, auto-validation (le relevé n'y est pas
éligible, voir `TenantAutoValidationServiceImpl`), partenaires (rien de nouveau dans l'API DFC), QR code de
vérification. Activation par le feature flag `das-student-status`.

Le relevé est retiré quand le locataire sort de ce périmètre : passage en `THIRD_PARTY` (étape Names) ou en couple ou
colocation (étape Application), voir `DasStudentStatusRemoval`. Le locataire peut aussi le retirer lui-même par
`DELETE /api/register/documentProfessional/dasStudentStatus`. Dans les deux cas le document est supprimé s'il n'a
aucun fichier déposé. Sinon il repasse `TO_PROCESS` et son PDF est régénéré sans le relevé.

Ce que voient les partenaires : le PDF du document et le dossier PDF complet, qui contiennent le relevé, comme pour
tout document. Jamais les données brutes.

## Flux

```
tenantv3 ──keycloak.login(idpHint=oidc, scope=das-student, ?dasStudentStatus=1)──▶ Keycloak ──/authorize identité + mesri_*──▶ FranceConnect
tenantv3 ◀── JWT ── Keycloak ◀── access_token FC (60 s, storeToken) ◀── FranceConnect
tenantv3 ──POST /api/register/documentProfessional/dasStudentStatus (Bearer JWT)──▶ api-tenant
api-tenant ──GET /realms/dossier-facile/broker/oidc/token (Bearer JWT, 5 s)──▶ Keycloak ──▶ access_token FC
api-tenant ──GET {base}/v3/mesri/statut_etudiant/france_connect?recipient=SIRET (Bearer FC, 15 s)──▶ API Particulier ──▶ MESR
api-tenant (transaction, locataire relu et verrouillé) : document STUDENT via saveStepRegister → ligne das_student_status (chiffrée)
                           → queue_message QUEUE_DOCUMENT_WATERMARK_PDF → TenantLog DAS_STUDENT_STATUS_FETCHED
pdf-generator (20 s plus tard) : relevé HTML → PDF, seul ou devant les fichiers déposés → watermarkFile du document
```

Le jeton FranceConnect vit 60 secondes et n'est pas rafraîchi : le front appelle le backend dès le retour de
FranceConnect, et toute nouvelle tentative repasse par FranceConnect. Un seul secret est en jeu, le contrat
FranceConnect de Keycloak ; API Particulier n'a besoin d'aucune clé en mode FranceConnect.

## Admission ou inscription

L'API renvoie `admissions[]` pour l'année en cours, un objet par établissement. Une admission signifie que
l'étudiant est au minimum pré-inscrit ; `est_inscrit = true` signifie que l'inscription est finalisée (procédure
complète, droits payés). Le champ dépend du scope `mesri_admission_inscrit` et peut manquer.

| `est_inscrit` | `EnrollmentStatus` | Badge PDF |
|---|---|---|
| `true` | `ENROLLED` | INSCRIT |
| `false` | `ADMITTED` | ADMIS |
| absent | `UNKNOWN` | STATUT NON TRANSMIS |


## Journalisation (`tenant_log`)

Chaque tentative qui passe le contrôle d'éligibilité laisse une ligne dans `tenant_log`, exportée vers la base
analytics par le task-scheduler. Un refus d'éligibilité à l'entrée (403) n'en laisse pas. Le même refus après les
appels externes, quand le locataire est sorti du périmètre entre-temps, est tracé en `DAS_STUDENT_STATUS_FAILED`.

| `log_type` | `log_details` |
|---|---|
| `DAS_STUDENT_STATUS_FETCHED` | `admissionCount`, `enrolledCount`, `admittedCount`, `unknownStatusCount`, `fcScope` (scopes accordés par FranceConnect) |
| `DAS_STUDENT_STATUS_FAILED` | `reason` (nom de l'exception, voir le tableau des codes HTTP) |


Codes HTTP renvoyés au front :

| Code | Cas | Exception |
|---|---|---|
| 200 | relevé stocké, `DasStudentStatusFetchModel` | |
| 403 | non éligible (flag, FranceConnect, `THIRD_PARTY`, dossier non `ALONE`) | `DasStudentStatusNotEligibleException` |
| 404 | étudiant inconnu du MESR (code API `25003`) ; sur `DELETE`, aucun relevé à retirer | `StudentUnknownToMesrException`, `DasStudentStatusNotFoundException` |
| 409 | jeton FC absent, expiré ou refusé par API Particulier (code `51502`), ou Keycloak qui ne le remet pas (403, autre erreur, injoignable) : relancer FranceConnect | `FranceConnectTokenUnavailableException` |
| 422 | 200 sans aucune admission | `NoAdmissionException` |
| 502 | autre réponse, dont un 404 sans le code `25003`, ou erreur réseau API Particulier | `ApiParticulierException` |
| 504 | Keycloak (5 s) ou API Particulier (`api-particulier.timeout-seconds`) sans réponse, ou 504 d'API Particulier (MESR trop lent) | `DasStudentStatusTimeoutException` |

401 est volontairement évité : l'intercepteur axios du front le traite comme une session perdue.

## Configuration

Propriétés api-tenant :

```
api-particulier.base-url=https://staging.particulier.api.gouv.fr   # vide = fonctionnalité inactive
api-particulier.recipient-siret=12006701200027                     # SIRET DGALN, donnée publique
api-particulier.timeout-seconds=15                                 # au-delà, 504 et message « délai dépassé » côté front
dossierfacile.das.encryption.key=                                  # env DOSSIERFACILE_DAS_ENCRYPTION_KEY, à poser aussi sur le pdf-generator
keycloak.server.url / keycloak.server.realm                        # déjà présents
```

Générer la clé : `openssl rand -base64 32`. Elle doit être identique sur api-tenant et pdf-generator ; en local,
`application-dev.properties` des deux modules.

Feature flag DB : `das-student-status`. La migration `20261209000000-add-das-student-status.xml`

Keycloak : réglages à faire dans la console admin, aucun dépôt ne les exporte. Au login, FranceConnect ne reçoit que
les scopes d'identité. Les scopes `mesri_*` ne partent que depuis l'écran étudiant, quand le front demande le client
scope `das-student`. Il faut une version de l'extension `MTES-MCT/Keycloak-FranceConnect` qui gère les scopes à la
demande (postérieure à la 7.7.1).

- Client scope `das-student`, rattaché en `Optional` au client Keycloak du front, et à lui seul
  (`dossier-facile-frontend`, `dossier-facile-frontend-localhost` en local). Keycloak répond `invalid_scope` à tout
  autre client qui le demande.
- Mapper « Hardcoded Role » (`oidc-hardcoded-role-mapper`, rôle `broker.read-token`) dans ce client scope. Keycloak ne
  remet le jeton FranceConnect sur `/broker/oidc/token` qu'à un jeton qui porte ce rôle. Sans le mapper, il
  répond 403 « Client not authorized to retrieve tokens ».
- IdP `oidc` :
  - `Client scope déclencheur` (`fc_on_demand_client_scope`) = `das-student` ;
  - `Scopes à la demande` (`fc_on_demand_scopes`) = `mesri_identite mesri_admissions mesri_admission_inscrit
    mesri_admission_regime_formation mesri_admission_commune_etudes mesri_admission_etablissement_etude` ;
  - aucun scope `mesri_*` dans `defaultScope`.
- Ne pas donner `read-token` aux utilisateurs, ni dans les rôles par défaut du realm ni à la main. Les clients
  partenaires sont en `fullScopeAllowed`, leurs jetons recopient tous les rôles de l'utilisateur : un partenaire
  pourrait alors récupérer le jeton FranceConnect et interroger API Particulier à la place du locataire.

Ordre de mise en production : l'extension, puis la configuration Keycloak, puis le front. Si le front part avant le
client scope, Keycloak refuse sa demande et la récupération échoue. Le login normal n'est pas touché.
