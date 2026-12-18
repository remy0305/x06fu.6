"""Remove unrelated packages copied during recovery from another local venv."""
import importlib.metadata as metadata
from pathlib import Path
import subprocess
import sys
from packaging.requirements import Requirement
from packaging.utils import canonicalize_name

expected = Path(__file__).resolve().parent / '.venv311'
if Path(sys.prefix).resolve() != expected.resolve():
    raise SystemExit('Run only with BE/.venv311/Scripts/python.exe')
installed = {canonicalize_name(d.metadata['Name']): d for d in metadata.distributions()}
pending = ['pip', 'setuptools', 'wheel', 'httpx']
pending += [Requirement(line).name for line in (expected.parent / 'requirements-runtime.txt').read_text().splitlines()
            if line.strip() and not line.startswith('#')]
keep = set()
while pending:
    name = canonicalize_name(pending.pop())
    if name in keep:
        continue
    keep.add(name)
    distribution = installed.get(name)
    if distribution:
        for raw in distribution.requires or []:
            requirement = Requirement(raw)
            if requirement.marker is None or requirement.marker.evaluate({'extra': ''}):
                pending.append(requirement.name)
extra = sorted(set(installed) - keep)
if extra:
    subprocess.run([sys.executable, '-m', 'pip', 'uninstall', '-y', *extra], check=True)
subprocess.run([sys.executable, '-m', 'pip', 'check'], check=True)
