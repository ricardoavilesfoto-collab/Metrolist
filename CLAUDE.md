# Metrolist Plus 14 — fork de Ricardo (rama `plus14`)

Esta rama es la versión de Ricardo basada en **Metrolist v14** (reescritura multiplataforma del original,
[MetrolistGroup/Metrolist](https://github.com/MetrolistGroup/Metrolist)). Responde siempre en español.
Ricardo trabaja solo con **Android**; la versión de escritorio e iOS no se tocan.

Las reglas técnicas del original están en AGENTS.md y aplican aquí:

@AGENTS.md

Excepciones a AGENTS.md en este fork:
- Ricardo es el dueño del fork. Haz commit cuando él pida un cambio, pero **nunca hagas `git push` (ni crees ramas
  en GitHub) sin su visto bueno explícito** para ese cambio.
- Los textos propios de Plus van en `shared/src/commonMain/composeResources/values/plus_strings.xml` (inglés) y
  `values-es/plus_strings.xml` (español, porque Ricardo usa la app en español). No toques los `strings.xml`.
- `CLAUDE.md`, `MIS-CAMBIOS.md` y `.github/workflows/metrolist-plus14.yml` son archivos propios del fork.
- Nunca subas el número de versión ni uses `git push --force`, `git rebase` sobre `plus14` o borres ramas
  o etiquetas `respaldo-*` sin permiso explícito.

## Ramas

- `ricardo` = Metrolist Plus 13, la app que Ricardo usa a diario. Sigue intacta mientras se prueba la 14.
- `plus14` = esta rama. Sale de `upstream/main` (v14), que no comparte historial con `ricardo`.
- Respaldo de la 13 antes de empezar: etiqueta `respaldo-plus13-2026-12-03`.

## Al hacer una modificación

1. Trabaja en `plus14`.
2. Agrega una entrada en `MIS-CAMBIOS.md` (qué, por qué, archivos, notas para sincronizar).
3. Prefiere archivos nuevos en `shared/src/commonMain/kotlin/com/metrolist/shared/plus/` y cambios de una línea
   marcados `// Metrolist Plus` en archivos del original: reducen conflictos al traer actualizaciones.
4. No cambies el esquema de la base de datos. Para guardar datos propios usa preferencias (`Settings`).

## Compilar

- Desde la nube no hay Android SDK: **no intentes `./gradlew`**.
- Cada push a `plus14` compila en GitHub (`.github/workflows/metrolist-plus14.yml`, variante `izzy`: sin Sentry
  ni actualizador) y publica el APK en el release `metrolist-plus-14` (prerelease). Se instala como
  **Metrolist Plus 14** (`com.metrolist.music.plus14`), aparte de Metrolist Plus.
- Ese workflow cancela la compilación anterior: no hagas otro push mientras una compilación está corriendo.
- Local (PC): `./gradlew :androidApp:assembleDebug` (JDK 25 y Android SDK).
