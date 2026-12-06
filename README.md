# StreamFlix

Proyecto de demostración de recomendaciones de películas.

## Estructura

- `frontend/`: página HTML y configuración de URLs.
- `modelo-api/`: API FastAPI y modelo `modelo_arbol_decision.joblib`.
- `streamflix-api/`: API Java que protege la API Key de TMDB.

## Ejecución local

1. Inicia la API Java en el puerto 8080.
2. Inicia la API Python en el puerto 8090.
3. Sirve `frontend/` con un servidor HTTP local, por ejemplo en el puerto 8765.

## Despliegue en Render

### Frontend

- Tipo: Static Site
- Root Directory: `frontend`

### API Python

- Tipo: Web Service
- Root Directory: `modelo-api`
- Build Command: `pip install -r requirements.txt`
- Start Command: `uvicorn api:app --host 0.0.0.0 --port $PORT`
- Variable: `FRONTEND_URL=https://TU-FRONTEND.onrender.com`

### API Java

- Tipo: Web Service
- Root Directory: `streamflix-api`
- Runtime: Docker
- Variable secreta: `TMDB_API_KEY=TU_API_KEY_V3`

Después de publicar las APIs, actualiza `frontend/config.js` con sus URLs públicas y vuelve a desplegar el frontend.
