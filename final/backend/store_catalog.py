from dataclasses import dataclass


@dataclass(frozen=True)
class Store:
    id: str
    name: str
    city: str
    latitude: float
    longitude: float

    def summary(self):
        return {"id": self.id, "name": self.name, "city": self.city}


DEFAULT_STORE_ID = "oneconnect-studio"
STORE_ZONE = "America/Los_Angeles"

CATALOG = {
    store.id: store
    for store in (
        Store(DEFAULT_STORE_ID, "OneConnect Demo Studio", "Mountain View, CA", 37.4220, -122.0841),
        Store("palo-alto-studio", "Palo Alto Demo Studio", "Palo Alto, CA", 37.4443, -122.1600),
        Store("sunnyvale-studio", "Sunnyvale Demo Studio", "Sunnyvale, CA", 37.3688, -122.0363),
    )
}


def find_store(store_id):
    return CATALOG.get(store_id) if isinstance(store_id, str) else None
