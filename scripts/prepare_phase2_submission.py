#!/usr/bin/env python3
"""Package the committed Phase 2 files without build output or local settings."""
import hashlib
import subprocess
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / 'output/CS166_Phase2_Final.zip'
PREFIX = 'CS166_Phase2/'


def main():
    dirty = subprocess.check_output(
        ['git', 'status', '--porcelain', '--untracked-files=no'], cwd=ROOT, text=True)
    if dirty.strip():
        raise SystemExit('Commit the final source and report before packaging.')
    tracked = set(subprocess.check_output(['git', 'ls-files'], cwd=ROOT, text=True).splitlines())
    files = {ROOT / 'README.md', ROOT / 'docs/er-diagram.png',
             ROOT / 'output/pdf/CS166_Phase2_Report.pdf',
             ROOT / 'output/CS166_Phase1/ER_Diagram.pdf',
             ROOT / 'interface/compile.sh', ROOT / 'scripts/test_phase2.py',
             ROOT / 'scripts/prepare_phase2_submission.py'}
    for pattern in ['interface/*.java', 'interface/lib/*', 'tests/java/*.java', 'sql/*.sql',
                    'docs/phase2-*.md', 'docs/phase2-*.txt',
                    'docs/phase2-evidence/*.png', 'docs/screenshots/phase2-*.png',
                    'output/CS166_Phase1/*.sh']:
        files.update(p for p in ROOT.glob(pattern) if p.is_file())
    files = sorted(files)
    for path in files:
        if not path.is_file() or path.is_symlink() or path.relative_to(ROOT).as_posix() not in tracked:
            raise SystemExit('Missing or uncommitted submission file: ' + str(path))
    commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    manifest = ''.join(hashlib.sha256(p.read_bytes()).hexdigest() + '  '
                       + p.relative_to(ROOT).as_posix() + '\n' for p in files)
    notes = ('CS166 Phase 2\nSource commit: ' + commit + '\n\n'
             'Start with README.md. Create your own application accounts; no default passwords are included.\n'
             'The report is output/pdf/CS166_Phase2_Report.pdf.\n'
             'The original teammate diagram is output/CS166_Phase1/ER_Diagram.pdf.\n'
             'Demo steps are docs/phase2-demo.md. Testing and server status are in docs/phase2-testing.md.\n'
             'MANIFEST.sha256 lists the exact included source and artifact hashes.\n')
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUTPUT, 'w', compression=zipfile.ZIP_DEFLATED) as archive:
        for path in files:
            archive.write(path, PREFIX + path.relative_to(ROOT).as_posix())
        archive.writestr(PREFIX + 'MANIFEST.sha256', manifest)
        archive.writestr(PREFIX + 'SUBMISSION.txt', notes)
    with zipfile.ZipFile(OUTPUT) as archive:
        if archive.testzip() is not None:
            raise SystemExit('ZIP integrity check failed.')
        for path in files:
            if archive.read(PREFIX + path.relative_to(ROOT).as_posix()) != path.read_bytes():
                raise SystemExit('ZIP member changed: ' + str(path))
    checksum = hashlib.sha256(OUTPUT.read_bytes()).hexdigest()
    OUTPUT.with_suffix('.zip.sha256').write_text(checksum + '  ' + OUTPUT.name + '\n')
    print('Created ' + str(OUTPUT) + ' (' + str(len(files)) + ' files; CRC and byte comparisons passed).')


if __name__ == '__main__':
    main()
