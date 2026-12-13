from pathlib import Path

import yaml

_DEFAULT = Path(__file__).resolve().parent.parent / "config" / "config.yaml"


def load_config(config_path: str | Path = _DEFAULT) -> dict:
    with open(config_path, "r") as file:
        return yaml.safe_load(file)
