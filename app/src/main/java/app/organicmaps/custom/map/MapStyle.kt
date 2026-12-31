package app.organicmaps.custom.map

import java.io.File

object MapStyle {
    fun json(mapFile: File?): String {
        val source = if (mapFile == null) {
            ""
        } else {
            val scheme = if (mapFile.name.endsWith(".pmtiles")) {
                "pmtiles://file://${mapFile.absolutePath}"
            } else {
                "mbtiles://${mapFile.absolutePath}"
            }
            """
            "omt": {
              "type": "vector",
              "url": "$scheme",
              "attribution": "© OpenStreetMap contributors © OpenMapTiles"
            }
            """.trimIndent()
        }
        val layers = if (mapFile == null) {
            """{ "id": "background", "type": "background", "paint": { "background-color": "#d9d3c5" } }"""
        } else {
            """
            { "id": "background", "type": "background", "paint": { "background-color": "#d9d3c5" } },
            { "id": "water", "type": "fill", "source": "omt", "source-layer": "water", "paint": { "fill-color": "#7eb6d9" } },
            { "id": "roads-casing", "type": "line", "source": "omt", "source-layer": "transportation",
              "filter": ["all", ["!=", "class", "rail"], ["!=", "class", "transit"]],
              "paint": { "line-color": "#3a3a3a", "line-width": ["interpolate", ["linear"], ["zoom"], 8, 1.2, 14, 5] } },
            { "id": "roads", "type": "line", "source": "omt", "source-layer": "transportation",
              "filter": ["all", ["!=", "class", "rail"], ["!=", "class", "transit"]],
              "paint": { "line-color": "#ffffff", "line-width": ["interpolate", ["linear"], ["zoom"], 8, 0.6, 14, 3] } },
            { "id": "road-names", "type": "symbol", "source": "omt", "source-layer": "transportation_name",
              "layout": {
                "symbol-placement": "line",
                "text-field": ["coalesce", ["get", "name:en"], ["get", "name"]],
                "text-font": ["Noto Sans Regular"],
                "text-size": 12
              },
              "paint": { "text-color": "#111111", "text-halo-color": "#ffffff", "text-halo-width": 1.4 } }
            """.trimIndent()
        }
        val sources = if (source.isEmpty()) "{}" else "{ $source }"
        return """
            {
              "version": 8,
              "name": "Lean roads",
              "glyphs": "asset://glyphs/{fontstack}/{range}.pbf",
              "sources": $sources,
              "layers": [ $layers ]
            }
        """.trimIndent()
    }
}
