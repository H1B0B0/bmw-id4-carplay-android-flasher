"""No keystore, fake signature or connection is needed to test publication refusals."""
from pathlib import Path
import os
import shutil
import subprocess
import textwrap
from version import code, plan

b4 = "lab-v0.1.0-beta.4"
b5 = "lab-v0.1.0-beta.5"
b6 = "lab-v0.1.0-beta.6"
b7 = "lab-v0.1.0-beta.7"
b8 = "lab-v0.1.0-beta.8"
b9 = "lab-v0.1.0-beta.9"
b10 = "lab-v0.1.0-beta.10"
b11 = "lab-v0.1.0-beta.11"
b12 = "lab-v0.1.0-beta.12"
b13 = "lab-v0.1.0-beta.13"
b14 = "lab-v0.1.0-beta.14"
b15 = "lab-v0.1.0-beta.15"
b16 = "lab-v0.1.0-beta.16"
prod = "v0.1.0-beta.1"
baseline = [prod, b4]
assert code(prod) == 100001 and code(b5) == 100005
assert code("v0.1.0-beta.98") < code("v0.1.0") < code("v0.1.1-beta.1")
assert plan(b5, baseline)["migration"] == "yes"
assert plan(b6, [b5] + baseline)["migration"] == "no"
assert plan(b6, [b5] + baseline)["previous"] == b5
history = baseline + [b7, b5, b8, b6]
assert plan(b9, history) == dict(tag=b9, code=100009, previous=b8, previous_code=100008, migration="no")
assert plan(b10, history + [b9]) == dict(tag=b10, code=100010, previous=b9, previous_code=100009, migration="no")
assert plan(b11, history + [b9, b10]) == dict(tag=b11, code=100011, previous=b10, previous_code=100010, migration="no")
assert plan(b12, history + [b9, b11, b10]) == dict(tag=b12, code=100012, previous=b11, previous_code=100011, migration="no")
assert plan(b13, history + [b9, b10, b11, b12]) == dict(tag=b13, code=100013, previous=b12, previous_code=100012, migration="no")
assert plan(b14, history + [b9, b10, b11, b12, b13]) == dict(tag=b14, code=100014, previous=b13, previous_code=100013, migration="no")
assert plan(b15, history + [b9, b10, b11, b12, b13, b14]) == dict(tag=b15, code=100015, previous=b14, previous_code=100014, migration="no")
assert plan(b16, history + [b9, b10, b11, b12, b13, b14, b15]) == dict(tag=b16, code=100016, previous=b15, previous_code=100015, migration="no")
for previous in (b7, b8, b9, b10, b11, b12, b13, b14, b15, b16):
    try:
        plan(previous, history + [b9, b10, b11, b12, b13, b14, b15, b16])
    except ValueError:
        continue
    raise AssertionError("Published tag accepted")
assert plan("v0.1.0-beta.2", [b6] + baseline)["previous"] == prod
assert plan(b5, baseline + ["v1.0.0"])["previous"] == b4
for bad in [b4, b5, "lab-v0.1.0", "lab-v0.1.0-beta.99", "lab-v0.1.0-beta.06",
            "lab-v0.1.0-beta.6\n", "lab-v0.1.0-beta.6-lab", "lab-v0.0.9-beta.98", prod]:
    try:
        plan(bad, baseline + [b5])
    except ValueError:
        continue
    raise AssertionError(bad)
try:
    plan(b5, [prod])
except ValueError:
    pass
else:
    raise AssertionError("Missing baseline accepted")

# Run the real workflow guard up to, but never including, the key-handling section.
workflow = (Path(__file__).parents[1] / ".github/workflows/android.yml").read_text()
guard = textwrap.dedent(workflow.split("# BEGIN signing checks\n")[1].split("# END signing checks")[0])
assert "keytool -genkeypair" not in workflow
assert "ID4_LAB_KEYSTORE_BASE64" in workflow and "ID4_LAB_KEYSTORE_PASSWORD" in workflow
config = dict(STORE="placeholder", PASS="placeholder", CERT="a" * 64, OTHER="b" * 64,
              PREVIOUS="lab-v0.1.0-beta.5", PREVIOUS_CERT="a" * 64, MIGRATION="no", TAG=b6, ALIAS="id4-lab")
bash = "bash"
if os.name == "nt":
    # Resolve Git Bash explicitly. The Windows system directory can otherwise select WSL.
    git = shutil.which("git.exe")
    if not git:
        raise RuntimeError("Git for Windows is required to exercise the shell guard")
    bash = str(Path(git).resolve().parents[1] / "bin" / "bash.exe")
    config.update(SYSTEMROOT=os.environ["SYSTEMROOT"], PATH="/usr/bin:/bin")

def check(expected, **changes):
    result = subprocess.run([bash, "-eu", "-c", guard], env={**config, **changes},
                            capture_output=True, text=True)
    assert (result.returncode == 0) == expected, result.stderr
    assert "placeholder" not in result.stdout + result.stderr
check(True)
check(True, PREVIOUS=b8, TAG=b9)
check(True, PREVIOUS=b9, TAG=b10)
check(True, PREVIOUS=b10, TAG=b11)
check(True, PREVIOUS=b11, TAG=b12)
check(True, PREVIOUS=b12, TAG=b13)
check(True, PREVIOUS=b13, TAG=b14)
check(True, PREVIOUS=b14, TAG=b15)
check(True, PREVIOUS=b15, TAG=b16)
check(True, MIGRATION="yes", PREVIOUS=b4, PREVIOUS_CERT="2a85520ffd3dbf6dcd9d8e4b70e366a5ae75a3c1dcaf112fd19fbb7f38615be0")
check(False, MIGRATION="yes", PREVIOUS_CERT="2a85520ffd3dbf6dcd9d8e4b70e366a5ae75a3c1dcaf112fd19fbb7f38615be0")
check(False, MIGRATION="yes", PREVIOUS=b4, PREVIOUS_CERT="")
for key in ["STORE", "PASS", "CERT", "PREVIOUS_CERT", "MIGRATION"]:
    check(False, **{key: ""})
check(False, CERT="A"*64)
check(False, CERT="a"*63)
check(False, PREVIOUS_CERT="b"*64)
check(False, OTHER="a"*64)
check(False, ALIAS="id4")
check(False, CERT="2a85520ffd3dbf6dcd9d8e4b70e366a5ae75a3c1dcaf112fd19fbb7f38615be0", MIGRATION="yes", PREVIOUS_CERT="")
print("Release policy passed for version order, channel isolation, missing secrets and signer continuity")
