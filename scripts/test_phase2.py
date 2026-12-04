#!/usr/bin/env python3
"""Run Phase 2 checks in a new temporary PostgreSQL database."""
import os
import argparse
import pty
import select
import signal
import shutil
import socket
import subprocess
import sys
import tempfile
import time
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

    def console(command, steps, log):
        # A real terminal lets Console.readPassword disable echo.
        pid, descriptor = pty.fork()
        if pid == 0:
            os.chdir(ROOT)
            os.execvpe(command[0], command, env)
        output = bytearray()
        cursor = 0
        deadline = time.monotonic() + 30
        status = None

        def reap(timeout):
            end = time.monotonic() + timeout
            while time.monotonic() < end:
                ended, child_status = os.waitpid(pid, os.WNOHANG)
                if ended:
                    return child_status
                time.sleep(0.05)
            raise TimeoutError('Terminal process did not exit in time.')

        def receive():
            if time.monotonic() > deadline:
                raise RuntimeError('Timed out waiting for the terminal menu.')
            if select.select([descriptor], [], [], 0.1)[0]:
                try:
                    chunk = os.read(descriptor, 65536)
                except OSError:
                    return False
                output.extend(chunk)
                return bool(chunk)
            return True

        try:
            for prompt, response in steps:
                marker = prompt.encode()
                while output.find(marker, cursor) < 0:
                    if not receive():
                        raise RuntimeError('Terminal closed before prompt: ' + prompt)
                cursor = output.find(marker, cursor) + len(marker)
                os.write(descriptor, response.encode())
            while receive():
                ended, child_status = os.waitpid(pid, os.WNOHANG)
                if ended:
                    status = child_status
                    break
            if status is None:
                status = reap(max(0.1, deadline - time.monotonic()))
            if not os.WIFEXITED(status) or os.WEXITSTATUS(status) != 0:
                raise RuntimeError('Terminal program failed: ' + output.decode(errors='replace'))
            text = output.decode(errors='replace')
            if 'Terminal-Test-2026' in text:
                raise RuntimeError('The terminal echoed a test password.')
            return text
        finally:
            failure_pending = sys.exc_info()[0] is not None
            (LOGS/log).write_bytes(output)
            os.close(descriptor)
            if status is None:
                try:
                    try:
                        os.kill(pid, signal.SIGTERM)
                    except ProcessLookupError:
                        pass
                    try:
                        reap(2)
                    except TimeoutError:
                        try:
                            os.kill(pid, signal.SIGKILL)
                        except ProcessLookupError:
                            pass
                        reap(2)
                except (OSError, TimeoutError) as cleanup_error:
                    if not failure_pending:
                        raise
                    print('Terminal cleanup also failed: ' + type(cleanup_error).__name__, file=sys.stderr)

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
        console(['sh', 'interface/compile.sh', '--setup'], [
            ('New staff username:', 'terminal_test\n'),
            ('Password:', 'Terminal-Test-2026\n'),
            ('Confirm password:', 'Terminal-Test-2026\n')], 'setup.txt')
        login = [('Staff username:', 'terminal_test\n'), ('Password:', 'Terminal-Test-2026\n')]
        menu = console(['sh', 'interface/compile.sh'], login + [
            ('MAIN MENU', 'not-a-number\n10\n')], 'console.txt')
        if 'MAIN MENU' not in menu:
            raise RuntimeError('The compiled console did not reach its main menu.')
        console(['sh', 'interface/compile.sh'], login + [('MAIN MENU', '\x04')], 'eof.txt')
        run(['psql', '-X', '-v', 'ON_ERROR_STOP=1', '-c',
             "DELETE FROM app_account WHERE username = 'terminal_test'"])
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
