# Site airgive.fr

Site statique (HTML et CSS, sans base de données, sans cookie, sans appel à un autre site).

## Contenu

- `index.html` : page d'accueil
- `confidentialite.html` : politique de confidentialité (adresse à déclarer dans la Play Console : `https://airgive.fr/confidentialite.html`)
- `mentions-legales.html` : mentions légales
- `assets/` : feuille de style, police, images
- `robots.txt`

## Hébergement : Vercel (depuis le 5 décembre 2026)

Le site est publié par Vercel, projet `airgive`, relié au dépôt GitHub avec `site/` comme dossier racine. Chaque modification de `site/` fusionnée dans `main` est mise en ligne toute seule, sans ordinateur allumé. `vercel.json` règle les adresses (pas de barre finale) et deux en-têtes de sécurité.

- Adresse principale : `https://airgive.fr`. `www.airgive.fr` redirige vers elle.
- DNS chez SiteGround : seuls l'enregistrement `A @` et l'enregistrement `www` pointent vers Vercel. Les emails (MX, SPF, DKIM, DMARC) restent chez SiteGround.
- L'ancien envoi automatique vers SiteGround a été retiré le 5 décembre 2026, une fois les DNS basculés vers Vercel.

## Page du QR code : `/app`

`app/index.html` envoie le visiteur vers Google Play sur Android, vers l'App Store sur iPhone et vers la page d'accueil sur ordinateur. Les trois destinations sont en haut du fichier, chacune sur une ligne.

## Visuels

Les captures (`assets/img/*.webp`, `partage.png`) sont des reconstitutions des écrans aux couleurs de la version 0.9.12 (bleu #0030FD, doré #FFC629, vert #0A9046). L'icône vient de `airgive/icone/finale/` dans les fichiers du projet.

## Ancienne mise en ligne chez SiteGround (archive)

Le plus simple est de confier toute la zone DNS à SiteGround : une seule modification chez Gandi, et le site comme les emails se règlent ensuite chez SiteGround. Les libellés des menus peuvent varier légèrement selon la version des interfaces.

1. **SiteGround, créer le site.** Websites > New Website > Existing Domain > saisir `airgive.fr` > choisir un site vide (« Skip & Create Empty Site »), sans WordPress.
2. **SiteGround, relever les serveurs de noms.** Dans la fiche du site (Websites > Site Details), SiteGround affiche deux « Name Servers », de la forme `ns1.siteground.net` et `ns2.siteground.net`. Copier les valeurs exactes affichées.
3. **Gandi, changer les serveurs de noms (déjà fait le 30/11/2026).** Nom de domaine > airgive.fr > onglet « Serveurs de noms » > Modifier > choisir « Externes » > coller les deux serveurs SiteGround > Enregistrer. Rien d'autre à modifier chez Gandi. Le changement prend de quelques minutes à 48 heures.
4. **SiteGround, déposer les fichiers.** Site Tools > Site > File Manager > dossier `public_html`. Supprimer le fichier d'attente par défaut s'il existe, puis déposer le contenu de l'archive : `index.html`, `confidentialite.html`, `mentions-legales.html`, `robots.txt` et le dossier `assets`. Le fichier `index.html` doit se trouver directement dans `public_html`.
5. **SiteGround, activer HTTPS.** Site Tools > Security > SSL Manager : installer un certificat Let's Encrypt pour `airgive.fr` (possible une fois le changement de l'étape 3 propagé). Puis Security > HTTPS Enforce : activer.
6. **SiteGround, créer l'adresse email.** Site Tools > Email > Accounts > créer `contact@airgive.fr`. Cette adresse est publiée sur le site : elle doit fonctionner.
7. **Vérifier.** Ouvrir `https://airgive.fr` et `https://airgive.fr/confidentialite.html` sur un téléphone et sur un ordinateur, puis envoyer un email de test à contact@airgive.fr.
