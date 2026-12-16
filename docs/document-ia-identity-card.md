# Analyse des cartes d'identité et des passeports par Document IA

## 1. Vue d'ensemble

Quand un usager dépose une carte d'identité ou un passeport, api-tenant envoie chaque fichier à Document IA. Au retour de tous les fichiers, le back vérifie trois points : la présence du document attendu, le nom et la date de validité. Le résultat est enregistré dans `document_analysis_report`, affiché aux opérateurs dans le BO et exposé au front.

Les cartes (`DocumentSubCategory.FRENCH_IDENTITY_CARD`) et les passeports (`FRENCH_PASSPORT`) partagent le feature flag `document-ia-identity-analysis`, pour qu'un même usager ait l'analyse sur les deux documents. Les profils concernés :

| Profil | Envoyé à Document IA |
|---|---|
| Locataire et partenaire | Oui |
| Garant personne physique, y compris celui du partenaire | Oui |
| Représentant d'un garant personne morale | Non |

Le représentant d'une personne morale est exclu parce que son nom complet est saisi dans un seul champ et stocké dans `firstName`. La comparaison avec le document donnerait de fausses alertes.

Les titres de séjour et permis de conduire ne sont pas analysés.

L'analyse ne bloque pas le dépôt et ne valide pas le document. Les cartes d'identité et les passeports ne font pas partie des documents éligibles à l'[auto-validation](auto-validation.md).

## 2. Règles des cartes d'identité

`CarteNationalIdentiteRulesValidationService` exécute les règles dans cet ordre.

| Règle | Bloquante | Résultat |
|---|---|---|
| `R_DOCUMENT_IA_ANALYSED` | Oui | Non concluant si l'analyse d'un fichier a échoué ou n'a jamais eu lieu, par exemple pour un fichier déposé avant l'activation |
| `R_DOCUMENT_IA_CLASSIFICATION` | Oui | Échec si aucun fichier n'est reconnu comme `cni` |
| `R_FRENCH_IDENTITY_CARD_NAME_MATCH` | Non | Compare le nom de la carte à celui du locataire ou du garant |
| `R_FRENCH_IDENTITY_CARD_EXPIRATION` | Non | Voir §3 |

Une règle bloquante qui ne passe pas arrête la suite.

### 2.1 Plusieurs fichiers

Un seul fichier reconnu comme carte suffit. Document IA ne reconnaît pas les récépissés de renouvellement et les classe en `autre`. Une règle stricte afficherait donc « non reconnu » à un usager qui suit notre consigne d'ajouter son récépissé.

En contrepartie, le nom et les dates sont lus uniquement sur les fichiers classés `cni`.

| Fichiers déposés, dans n'importe quel ordre | Résultat |
|---|---|
| Carte valide et passeport | Validé, le passeport est ignoré |
| Carte expirée et récépissé | Carte expirée |
| Carte expirée et passeport valide | Carte expirée |
| Passeport seul ou récépissé seul | Carte non reconnue |
| Deux cartes avec des dates différentes | Validité non concluante |

Le recto et le verso peuvent être dans deux fichiers. Leurs champs sont alors réunis.

Le rapport est retiré du document si l'usager change de type de pièce ou supprime le dernier fichier analysé.

### 2.2 Cartes étrangères

Document IA classe aussi les cartes d'identité étrangères en `cni`. Elles suivent les mêmes règles, sans la prolongation de 5 ans. Si une carte dépassée remplit les conditions de la prolongation mais que son numéro n'a pas 12 caractères, la validité est non concluante. La carte peut être étrangère, ou le numéro d'une carte française peut être mal lu.

Pour distinguer les cartes étrangères, on pourrait utiliser le champ `nationalite` extrait par Document IA. Ce champ n'est pas conservé aujourd'hui, et il n'est pas lu quand l'usager dépose seulement le verso.

## 3. Date de validité des cartes

La carte est valide jusqu'à sa date d'expiration incluse.

### 3.1 Prolongation de 5 ans

L'article 10 du décret n° 2013-1188 du 18 décembre 2013 prolonge de 5 ans la validité des cartes françaises délivrées à un majeur entre le 2 janvier 2004 et le 31 décembre 2013. La date imprimée sur la carte ne change pas. Service-public.fr décrit la règle dans les fiches F32303 et F35005.

La date de délivrance permet de distinguer une ancienne carte d'une nouvelle, qui n'existe que depuis 2021. Le numéro ne suffit pas, car Document IA lit parfois un nombre à 12 chiffres au verso des nouvelles cartes.

Les dernières cartes prolongées expirent le 30 décembre 2028. Le calcul pourra être supprimé après cette date.

## 4. Passeports

`PassportRulesValidationService` suit le même ordre que les cartes, avec les règles `R_PASSPORT_NAME_MATCH` et `R_PASSPORT_EXPIRATION`. Les différences :

- Au moins un fichier doit être classé `passeport`. Le nom et la date sont lus uniquement sur ces fichiers. Une carte d'identité déposée seule à la place du passeport donne « non reconnu », même si elle est valide.
- Document IA classe les passeports français et étrangers dans le même type. Ils suivent les mêmes règles.
- Le passeport est valide jusqu'à la date imprimée incluse, sans prolongation.
- Quand Document IA ne trouve pas le nom ou le prénom d'un passeport, il renvoie le texte `"null"`, car ces champs sont obligatoires dans son schéma. Le back traite ce texte comme un nom manquant : la règle est non concluante, ou lit le nom sur l'autre fichier si les deux pages sont déposées séparément.
- Le back conserve seulement `nom`, `prenom` et `date_expiration`. Le numéro et la bande MRZ ne sont pas enregistrés, ni le contenu du 2D-Doc quand l'usager dépose une carte d'identité à la place du passeport.

## 5. Limites connues

- Les anciennes cartes portent leurs dates au verso. Si l'usager dépose seulement le recto, la validité est non concluante et aucune alerte ne s'affiche.
- Si l'usager dépose deux cartes ou deux passeports différents, par exemple l'ancien et le nouveau, leurs informations sont mélangées. La validité est non concluante si les dates diffèrent, et le nom vient du dernier fichier lu.
- Si l'usager dépose seulement la page du passeport sans photo, elle est reconnue comme passeport. Le nom et la validité sont non concluants, et aucune alerte ne s'affiche.
- Si la date d'expiration d'un passeport est illisible, Document IA peut la déduire de la date de délivrance en ajoutant 10 ans. Le résultat est faux pour un passeport valable 5 ans.
- Document IA ne donne pas le nom d'usage. Une personne qui a saisi seulement son nom marital peut recevoir une erreur de nom.
