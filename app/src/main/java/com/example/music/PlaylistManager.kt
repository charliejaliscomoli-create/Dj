package com.example.music

class PlaylistManager {

    val djSessionPresets: List<DjSessionPreset> = listOf(
        DjSessionPreset(
            id = "norteno_clasico",
            title = "Norteño Clásico",
            subtitle = "Los Cadetes de Linares, Ramón Ayala, Los Invasores",
            genreOrEra = "Norteño clásico",
            promptToDj = "Inicia una sesión de música norteña clásica y recomiéndame la primera canción con contexto.",
            fallbackSearchQuery = "Los Cadetes de Linares Ramón Ayala éxitos norteño clásico"
        ),
        DjSessionPreset(
            id = "banda",
            title = "Música de Banda",
            subtitle = "Banda El Recodo, La Arrolladora, MS",
            genreOrEra = "Banda sinaloense",
            promptToDj = "Arma una sesión de música de banda sinaloense para buen ambiente.",
            fallbackSearchQuery = "Banda El Recodo La Arrolladora éxitos banda"
        ),
        DjSessionPreset(
            id = "romantica",
            title = "Noche Romántica",
            subtitle = "Juan Gabriel, José José, Los Bukis, Rocío Dúrcal",
            genreOrEra = "Balada romántica",
            promptToDj = "Pon una sesión romántica clásica en español y propón una buena secuencia.",
            fallbackSearchQuery = "Los Bukis José José baladas románticas clásicos"
        ),
        DjSessionPreset(
            id = "reunion",
            title = "Para una Reunión",
            subtitle = "Éxitos variados, cumbia, pop latino y clásicos",
            genreOrEra = "Reunión / Convivio",
            promptToDj = "Prepara música para una reunión con amigos en ambiente relajado pero animado.",
            fallbackSearchQuery = "Música para reunión convivio éxitos en español"
        ),
        DjSessionPreset(
            id = "trabajo",
            title = "Enfoque y Trabajo",
            subtitle = "Lo-fi, jazz suave e instrumental sin distracciones",
            genreOrEra = "Instrumental / Focus",
            promptToDj = "Pon música instrumental tranquila para concentrarme y trabajar.",
            fallbackSearchQuery = "Instrumental focus lo-fi beats para trabajar"
        ),
        DjSessionPreset(
            id = "viaje",
            title = "Carretera y Viaje",
            subtitle = "Clásicos para cantar en el camino",
            genreOrEra = "Roadtrip",
            promptToDj = "Arma una sesión para viajar en carretera con canciones memorables.",
            fallbackSearchQuery = "Clásicos en español e inglés para viajar en carretera"
        ),
        DjSessionPreset(
            id = "noventas",
            title = "Clásicos de los 90",
            subtitle = "Pop, rock y hits noventeros",
            genreOrEra = "Década de los 90",
            promptToDj = "Pon música de los años 90 en español e inglés que marque época.",
            fallbackSearchQuery = "Éxitos de los años 90 en español e inglés"
        ),
        DjSessionPreset(
            id = "rock_espanol",
            title = "Rock en Español",
            subtitle = "Caifanes, Soda Stereo, Enanitos Verdes, Maná",
            genreOrEra = "Rock en español",
            promptToDj = "Inicia una sesión de rock en español clásico con una buena transición.",
            fallbackSearchQuery = "Caifanes Soda Stereo Enanitos Verdes rock en español"
        ),
        DjSessionPreset(
            id = "fiesta",
            title = "Modo Fiesta",
            subtitle = "Cumbia sonidera, reggaetón, salsa y energía alta",
            genreOrEra = "Fiesta",
            promptToDj = "Sube la energía con una sesión para fiesta latina.",
            fallbackSearchQuery = "Mix fiesta cumbia salsa éxitos latinos"
        ),
        DjSessionPreset(
            id = "instrumental",
            title = "Instrumental & Acústico",
            subtitle = "Guitarra acústica, piano y soundtracks",
            genreOrEra = "Instrumental",
            promptToDj = "Quiero música instrumental elegante para descansar.",
            fallbackSearchQuery = "Música instrumental guitarra acústica piano relajante"
        )
    )
}
