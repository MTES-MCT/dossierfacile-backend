# Analyse des cartes d'identité par Document IA

## 1. Vue d'ensemble

Quand un usager dépose une carte d'identité, api-tenant envoie chaque fichier à Document IA. Au retour de tous les fichiers, le back vérifie trois points : la présence d'une carte d'identité, le nom et la date de validité. Le résultat est enregistré dans `document_analysis_report`, affiché aux opérateurs dans le BO et exposé au front.

Documents concernés (`DocumentSubCategory.FRENCH_IDENTITY_CARD`) :

| Profil | Envoyé à Document IA |
|---|---|
| Locataire et partenaire | Oui |
| Garant personne physique, y compris celui du partenaire | Oui |
| Représentant d'un garant personne morale | Non |

Le représentant d'une personne morale est exclu parce que son nom complet est saisi dans un seul champ et stocké dans `firstName`. La comparaison avec la carte donnerait de fausses alertes.

Les passeports, titres de séjour et permis de conduire ne sont pas analysés.

L'analyse ne bloque pas le dépôt et ne valide pas le document. Les cartes d'identité ne font pas partie des documents éligibles à l'[auto-validation](auto-validation.md).

## 2. Règles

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

## 3. Date de validité

La carte est valide jusqu'à sa date d'expiration incluse.

### 3.1 Prolongation de 5 ans

L'article 10 du décret n° 2013-1188 du 18 décembre 2013 prolonge de 5 ans la validité des cartes françaises délivrées à un majeur entre le 2 janvier 2004 et le 31 décembre 2013. La date imprimée sur la carte ne change pas. Service-public.fr décrit la règle dans les fiches F32303 et F35005.

La date de délivrance permet de distinguer une ancienne carte d'une nouvelle, qui n'existe que depuis 2021. Le numéro ne suffit pas, car Document IA lit parfois un nombre à 12 chiffres au verso des nouvelles cartes.

Les dernières cartes prolongées expirent le 30 décembre 2028. Le calcul pourra être supprimé après cette date.

## 4. Limites connues

- Les anciennes cartes portent leurs dates au verso. Si l'usager dépose seulement le recto, la validité est non concluante et aucune alerte ne s'affiche.
- Si l'usager dépose deux cartes différentes, par exemple l'ancienne et la nouvelle, leurs informations sont mélangées. La validité est non concluante si les dates diffèrent, et le nom vient du dernier fichier lu.
- Document IA ne donne pas le nom d'usage. Une personne qui a saisi seulement son nom marital peut recevoir une erreur de nom.
