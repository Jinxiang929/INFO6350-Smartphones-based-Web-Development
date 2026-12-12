from math import asin, cos, radians, sin, sqrt

from flask import Blueprint, jsonify, request

from auth import require_access_token
from store_catalog import CATALOG

stores = Blueprint("stores", __name__, url_prefix="/api/stores")
SEARCH_RADIUS_KM = 25
EARTH_RADIUS_KM = 6371.0


def distance_km(latitude, longitude, target_latitude, target_longitude):
    source_lat = radians(latitude)
    target_lat = radians(target_latitude)
    delta_lat = target_lat - source_lat
    delta_lon = radians(target_longitude - longitude)
    haversine = sin(delta_lat / 2) ** 2 + cos(source_lat) * cos(target_lat) * sin(delta_lon / 2) ** 2
    return 2 * EARTH_RADIUS_KM * asin(sqrt(min(1.0, haversine)))


@stores.get("")
@require_access_token
def list_stores():
    return jsonify([store.summary() for store in CATALOG.values()])


@stores.post("/nearby")
@require_access_token
def nearby_stores():
    payload = request.get_json(silent=True)
    if not isinstance(payload, dict):
        return jsonify(error="Send a JSON object."), 400

    latitude = payload.get("latitude")
    longitude = payload.get("longitude")
    if not (
        type(latitude) in (int, float) and -90 <= latitude <= 90
        and type(longitude) in (int, float) and -180 <= longitude <= 180
    ):
        return jsonify(error="Send a valid latitude and longitude."), 400

    nearby = []
    for store in CATALOG.values():
        distance = distance_km(latitude, longitude, store.latitude, store.longitude)
        if distance <= SEARCH_RADIUS_KM:
            nearby.append((distance, store))

    return jsonify(
        radius_km=SEARCH_RADIUS_KM,
        stores=[
            {**store.summary(), "distance_km": round(distance, 2)}
            for distance, store in sorted(nearby, key=lambda item: (item[0], item[1].id))
        ],
    )
