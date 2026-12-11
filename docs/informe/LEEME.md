# Informe del proyecto – Taller de Innovación Tecnológica

| Archivo o carpeta | Contenido |
|---|---|
| `Informe_ApiVance_Monitor.tex` | Fuente LaTeX del informe |
| `Informe_ApiVance_Monitor.pdf` | Informe final compilado, con formato APA 7.ª edición (trabajo de estudiante) |
| `enunciado/` | Enunciado original de la práctica  |
| `figuras/` | Figuras usadas por el informe (fotos recortadas, logotipo, capturas, gráficos) |
| `imagenes/` | Fotografías originales del proyecto |
| `codigo/` | Copias del código fuente citadas en el anexo |
| `recursos/` | Logotipo original de la plantilla y captura de audio usada en las figuras |
| `scripts/generar_figuras.py` | Regenera las figuras a partir de los datos y el código reales |
| `template.docx` | Plantilla de portada de referencia |

## Compilar

Requiere XeLaTeX (TeX Live/MiKTeX) o [Tectonic](https://tectonic-typesetting.github.io/). Usa Times New Roman y Consolas si están instaladas; si no, TeX Gyre Termes y Latin Modern Mono.

```bash
cd docs/informe
tectonic Informe_ApiVance_Monitor.tex
# o bien: xelatex Informe_ApiVance_Monitor.tex (dos veces, para el índice)
```

Para regenerar las figuras (opcional): `python scripts/generar_figuras.py`. La serie histórica se descarga de Supabase solo si existe `.secrets/bee.local.json`.

## Presentación

`APIVANCE_Presentacion.pptx` (21 diapositivas con notas del orador) se genera con `scripts/generar_pptx.py` a partir de las diapositivas de `presentacion/`. Las evidencias de terminal (Supabase CLI, monitor serie, PlatformIO, Gradle) se generan con `scripts/generar_evidencias.py` y `scripts/generar_tabla_supabase.py` a partir de salidas reales registradas el 24/11/2026.
