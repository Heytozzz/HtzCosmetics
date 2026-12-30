# Privacy / Privacidad

*Español más abajo.*

## English

HtzCosmetics talks to two addresses of ours only:

- `heytozzz.github.io` (GitHub Pages): downloads the signed list of cosmetics and their files.
  GitHub may log your IP address like any website.
- `htzcosmetics.htzcosmetics-backend.workers.dev` (Cloudflare Workers): saves which cosmetics you wear and
  tells the mod which cosmetics nearby players wear.

Only if you use the skins window, or someone near you changed their skin with the mod, it also connects to Mojang's own services:

- `api.minecraftservices.com`: puts the skin you choose on your Minecraft account, as the launcher does.
- `textures.minecraft.net`: downloads skins.

Only on servers in offline mode (`online-mode=false`), it also asks `api.minecraftservices.com` which Minecraft account has
the name of each player near you, because those servers do not say it. Only the names are sent, without your access token.

**What we store:** your Minecraft UUID, the ids of the cosmetics you have equipped (with the colours you chose),
which pieces of your armour you chose to hide, and when you last changed them; while you play an emote, its id and when it started (deleted when it stops, or replaced by your next emote if the game closes first). If you change your skin with the mod, the name of its texture on Mojang's server, the type of arms and when you changed it, for 48 hours, so that others see it without you rejoining. Nothing else: no name, no email, no IP address, no chat, no server address.

**What is sent but not stored:**

- When you sign in, your game proves who you are with the player certificate Mojang gives every account. Your
  private key never leaves your computer.
- When you change your skin with the mod, the picture and your Minecraft access token go to Mojang, and only to Mojang.
  The mod uses that token for nothing else, and our server never sees it.
- To show other players' cosmetics, the mod sends their UUIDs (players near you). Together with your IP
  address, this could reveal who plays near whom; we do not record it.
- Cloudflare, which runs the server, sees IP addresses to block abuse (rate limits) and may keep short-lived
  logs under its own privacy policy.

**Changing your cosmetics** also flips one unused bit of your skin settings so nearby players with the mod
refresh at once. Servers can see that bit, which tells them you use the mod.

Favourite colours, locks, saved sets and saved emote pages stay in `config/htzcosmetics.json`, and saved skins in `htzcosmetics/skins`, on your
computer. They are never sent; a skin is only sent, to Mojang, when you put it on. The "Edit online" button opens
`heytozzz.github.io/HtzSkins` in your browser with the name of your skin's texture in the address.

**Deleting your data:** unequipping everything in the wardrobe (with your armour shown) deletes your entry. You can also ask on the
[issue tracker](https://github.com/Heytozzz/HtzCosmetics/issues) and we will delete your entry.
The server also supports deletion directly (`DELETE /v1/me`).

## Español

HtzCosmetics solo se conecta a dos direcciones nuestras:

- `heytozzz.github.io` (GitHub Pages): descarga la lista firmada de cosméticos y sus archivos. GitHub puede
  registrar tu IP como cualquier web.
- `htzcosmetics.htzcosmetics-backend.workers.dev` (Cloudflare Workers): guarda qué cosméticos llevas y le dice
  al mod qué llevan los jugadores cercanos.

Solo si usas la ventana de skins, o si alguien cerca cambió la suya con el mod, se conecta también a los servicios de Mojang:

- `api.minecraftservices.com`: pone la skin que elijas en tu cuenta de Minecraft, como hace el launcher.
- `textures.minecraft.net`: descarga skins.

Solo en servidores en modo offline (`online-mode=false`), pregunta también a `api.minecraftservices.com` qué cuenta de
Minecraft tiene el nombre de cada jugador cercano, porque esos servidores no lo dicen. Solo se envían los nombres, sin tu token de acceso.

**Qué guardamos:** tu UUID de Minecraft, los ids de los cosméticos equipados (con los colores que elegiste), qué piezas de
tu armadura decidiste ocultar y cuándo los cambiaste por última vez; mientras haces un emote, su id y cuándo empezó (se borra al terminar, o lo sustituye tu siguiente emote si el juego se cierra antes). Si cambias de skin con el mod, el nombre de su textura en el servidor de Mojang, el tipo de brazos y cuándo la cambiaste, durante 48 horas, para que los demás la vean sin que vuelvas a entrar. Nada más: ni nombre, ni email, ni IP, ni chat, ni servidor.

**Qué se envía pero no se guarda:**

- Al iniciar sesión, el juego demuestra quién eres con el certificado de jugador que Mojang da a cada cuenta.
  Tu clave privada nunca sale de tu PC.
- Al cambiar de skin con el mod, la imagen y tu token de acceso de Minecraft van a Mojang, y solo a Mojang. El mod no usa
  ese token para nada más, y nuestro servidor nunca lo ve.
- Para mostrar los cosméticos de otros, el mod envía sus UUID (jugadores cerca de ti). Junto con tu IP, eso
  podría revelar quién juega cerca de quién; no lo registramos.
- Cloudflare, que aloja el servidor, ve las IP para frenar abusos (límites de peticiones) y puede guardar
  registros temporales según su propia política de privacidad.

**Al cambiar de cosméticos** se activa un bit sin uso de tus ajustes de skin para que los jugadores cercanos
con el mod se actualicen al momento. Los servidores pueden ver ese bit y saber que usas el mod.

Los colores favoritos, los candados, los sets y las páginas de emotes guardadas se quedan en `config/htzcosmetics.json`, y las skins guardadas en
`htzcosmetics/skins`, en tu PC. Nunca se envían; una skin solo se envía, a Mojang, cuando te la pones. El botón «Editar en la
web» abre `heytozzz.github.io/HtzSkins` en tu navegador con el nombre de la textura de tu skin en la dirección.

**Borrar tus datos:** al quitarte todo en el guardarropa (con la armadura visible) se borra tu entrada. También puedes pedirlo en el
[gestor de incidencias](https://github.com/Heytozzz/HtzCosmetics/issues) y borraremos tu entrada.
El servidor también permite borrarlos directamente (`DELETE /v1/me`).
