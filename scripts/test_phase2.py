#!/usr/bin/env python3
"""Run Phase 2 checks in a new temporary PostgreSQL database."""
import os
import argparse
import shutil
import socket
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LOGS = ROOT / 'tmp/phase2-tests'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gui', action='store_true', help='also test the Swing GUI; requires a desktop session')
    args = parser.parse_args()
    for tool in ['initdb', 'pg_ctl', 'createdb', 'psql']:
        if not shutil.which(tool):
            raise SystemExit(f'{tool} is required on PATH.')
    java = str(Path(os.environ['JAVA_HOME'])/'bin/java') if os.environ.get('JAVA_HOME') else 'java'
    try:
        subprocess.run([java, '-version'], check=True, capture_output=True)
    except (OSError, subprocess.CalledProcessError):
        raise SystemExit('A JDK is required. Put Java on PATH or set JAVA_HOME.')
    LOGS.mkdir(parents=True, exist_ok=True)
    folder = Path(tempfile.mkdtemp(prefix='cs166-phase2-test-'))
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        port = str(sock.getsockname()[1])
    env = os.environ.copy()
    env.pop('PGSERVICE', None)
    env.pop('PGSERVICEFILE', None)
    env.update(PGHOST='127.0.0.1', PGPORT=port, PGUSER='cs166_test',
               PGPASSWORD='', PGDATABASE='cs166_test', DB_NAME='cs166_test',
               DB_USER='cs166_test', CS166_TEST_DATABASE='true', LC_ALL='C')

    def run(command, log=None, check=True, input=None, timeout=120):
        result = subprocess.run(command, cwd=ROOT, env=env, input=input, text=True,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
        if log:
            (LOGS/log).write_text(result.stdout)
        if check and result.returncode:
            print(result.stdout)
            raise RuntimeError(f'Failed: {command[0]} (exit {result.returncode})')
        return result

    started = False
    try:
        run(['initdb', '-D', str(folder/'data'), '--username=cs166_test',
             '--auth=trust', '--no-locale', '--encoding=UTF8'], 'initdb.txt')
        run(['pg_ctl', '-D', str(folder/'data'), '-l', str(folder/'server.log'),
             '-o', f'-k {folder} -p {port} -c listen_addresses=127.0.0.1', '-w', 'start'])
        started = True
        run(['createdb', 'cs166_test'])
        run(['psql', '-X', '-v', 'ON_ERROR_STOP=1', '-f', 'sql/load.sql'], 'load.txt')
        checks = run(['psql', '-X', '-qAt', '-v', 'ON_ERROR_STOP=1',
                      '-f', 'sql/test_constraints.sql'], 'database-checks.txt')
        if checks.stdout.count('NOTICE:  PASS:') != 42:
            raise RuntimeError('Expected all 42 existing database checks to pass.')
        # The optional indexes must be safe to apply more than once.
        for _ in range(2):
            run(['psql', '-X', '-v', 'ON_ERROR_STOP=1', '-f', 'sql/create_indexes.sql'])
        run(['psql', '-X', '-v', 'ON_ERROR_STOP=1', '-f', 'sql/phase2_features.sql'], 'features-reload.txt')
        print('PASS: fresh schema, sample data, 42 database checks, and idempotent indexes')
        java_tests = run(['sh', 'interface/compile.sh', '--test'], 'java-tests.txt')
        print(java_tests.stdout)
        # Exercise the actual entrypoint too, including validation and EOF exit.
        console = run(['sh', 'interface/compile.sh'], 'console.txt',
                      input='not-a-number\n10\n', timeout=15)
        if 'MAIN MENU' not in console.stdout:
            raise RuntimeError('The compiled console did not reach its main menu.')
        run(['sh', 'interface/compile.sh'], 'eof.txt', input='', timeout=15)
        # A missing database tests JDBC connection errors without relying on a
        # particular port being closed. This must return failure, not success.
        missing_env = env.copy()
        missing_env['DB_NAME'] = 'cs166_database_does_not_exist'
        connection = subprocess.run(['sh', 'interface/compile.sh'], cwd=ROOT,
                                    env=missing_env, input='10\n', text=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=30)
        (LOGS/'connection-error.txt').write_text(connection.stdout)
        if connection.returncode == 0:
            raise RuntimeError('A failed database connection returned exit status zero.')
        print('PASS: compiled menu, invalid choice, EOF, and connection failure')
        access_tests = run(['sh', 'interface/compile.sh', '--access-test'], 'access-tests.txt')
        print(access_tests.stdout)
        if args.gui:
            gui_tests = run(['sh', 'interface/compile.sh', '--gui-test'], 'gui-tests.txt', timeout=240)
            print(gui_tests.stdout)
        print('All Phase 2 checks passed. Logs: tmp/phase2-tests/')
    finally:
        if started:
            stopped = run(['pg_ctl', '-D', str(folder/'data'), '-m', 'fast', '-w', 'stop'], check=False)
            if stopped.returncode:
                raise RuntimeError(f'Could not stop temporary server; data retained at {folder}')
        shutil.rmtree(folder)


if __name__ == '__main__':
    main()
