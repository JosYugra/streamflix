import os
from pathlib import Path

import joblib
import pandas as pd
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field


BASE_DIR = Path(__file__).resolve().parent
DEFAULT_MODEL = BASE_DIR / "modelo_arbol_decision.joblib"
MODEL_PATH = Path(os.getenv("MODEL_PATH", DEFAULT_MODEL))

try:
    paquete = joblib.load(MODEL_PATH)
    modelo = paquete["modelo"]
    codificador = paquete["codificador_generos"]
    columnas = paquete["columnas"]
except Exception as error:
    raise RuntimeError(f"No se pudo cargar el modelo desde {MODEL_PATH}: {error}") from error


class PredictionRequest(BaseModel):
    userId: str = Field(..., description="Identificador del usuario")
    runtime: float | None = Field(None, description="Duración de la película en minutos")
    popularity: float | None = None
    vote_average: float | None = None
    release_year: float | None = None
    genres: list[str] = Field(default_factory=list)


app = FastAPI(title="StreamFlix Model API", version="1.0.0")
frontend_url = os.getenv("FRONTEND_URL", "http://localhost:8765")
app.add_middleware(
    CORSMiddleware,
    allow_origins=[frontend_url, "http://localhost:8765", "http://127.0.0.1:8765"],
    allow_credentials=False,
    allow_methods=["GET", "POST"],
    allow_headers=["*"],
)


@app.get("/health")
def health():
    return {"ok": True, "model": MODEL_PATH.name, "features": len(columnas)}


@app.post("/api/modelo/predecir")
def predict(payload: PredictionRequest):
    try:
        valid_genres = [genre for genre in payload.genres if genre in codificador.classes_]
        genres_encoded = codificador.transform([valid_genres])
        genres_df = pd.DataFrame(
            genres_encoded,
            columns=[f"genero_{genre}" for genre in codificador.classes_],
        )

        base = pd.DataFrame([{
            "userId": str(payload.userId),
            "runtime": payload.runtime,
            "popularity": payload.popularity,
            "vote_average": payload.vote_average,
            "release_year": payload.release_year,
        }])
        entrada = pd.concat([base, genres_df], axis=1)
        entrada = entrada.reindex(columns=columnas, fill_value=0)

        prediction = int(modelo.predict(entrada)[0])
        probability = float(modelo.predict_proba(entrada)[0, 1])
        return {
            "preferencia": prediction,
            "etiqueta": "Positiva" if prediction == 1 else "No positiva",
            "probabilidad_positiva": round(probability, 4),
            "usuario": payload.userId,
            "generos_utilizados": valid_genres,
        }
    except Exception as error:
        raise HTTPException(status_code=400, detail=str(error)) from error
