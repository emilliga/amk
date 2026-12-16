import { once } from 'node:events';

// Ports fetch refuses by specification (https://fetch.spec.whatwg.org/#bad-port). listen(0) on Windows sometimes
// assigns one (often 6665-6669), and fetch then fails with "bad port", which looked like a flaky test.
const blocked = new Set([
    1, 7, 9, 11, 13, 15, 17, 19, 20, 21, 22, 23, 25, 37, 42, 43, 53, 69, 77, 79, 87, 95, 101, 102, 103, 104, 109, 110,
    111, 113, 115, 117, 119, 123, 135, 137, 139, 143, 161, 179, 389, 427, 465, 512, 513, 514, 515, 526, 530, 531, 532,
    540, 548, 554, 556, 563, 587, 601, 636, 989, 990, 993, 995, 1719, 1720, 1723, 2049, 3659, 4045, 4190, 5060, 5061,
    6000, 6566, 6665, 6666, 6667, 6668, 6669, 6679, 6697, 10080,
]);

/** Listens on a loopback port fetch accepts and closes the server, including kept-alive sockets, after the test. */
export async function listenForFetch(t, server) {
    for (;;) {
        server.listen(0, '127.0.0.1');
        await once(server, 'listening');
        if (!blocked.has(server.address().port)) break;
        await new Promise(resolve => server.close(resolve));
    }
    t.after(() => { server.closeAllConnections(); server.close(); });
    return 'http://127.0.0.1:' + server.address().port;
}
