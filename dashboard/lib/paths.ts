// The walkways drawn on the site map, as a graph (map pixels). People walk along these.

export const NODES: [number, number][] = [
  [75, 170], [150, 315], [325, 332], [260, 491], [285, 738], [290, 872], [520, 888], [530, 700],
  [580, 542], [425, 490], [470, 410], [635, 325], [885, 320], [988, 300], [720, 615], [888, 552],
  [665, 710], [720, 815], [530, 815], [978, 815], [1048, 815], [1048, 560], [1150, 578],
  [1150, 1095], [775, 815], [635, 460], [120, 491],
];

const EDGES: [number, number][] = [
  [0, 1], [1, 2], [1, 3], [2, 3], [2, 11], [11, 12], [12, 13], [2, 10], [10, 8], [3, 9], [9, 8],
  [3, 4], [4, 5], [4, 7], [7, 8], [4, 18], [4, 6], [5, 6], [6, 18], [18, 7], [8, 25], [25, 11],
  [8, 14], [14, 15], [15, 12], [14, 16], [16, 18], [16, 17], [17, 18], [17, 24], [24, 19],
  [14, 24], [15, 19], [19, 20], [20, 21], [21, 15], [21, 22], [22, 23], [20, 23], [13, 22], [26, 3],
];

const distance = (a: number, b: number) =>
  Math.hypot(NODES[a][0] - NODES[b][0], NODES[a][1] - NODES[b][1]);

/** NEXT[from * n + to] = the node to walk to after `from` on the shortest route to `to`. */
export const NEXT = (() => {
  const n = NODES.length;
  const dist = Array.from({ length: n }, (_, i) =>
    Array.from({ length: n }, (_, j) => (i === j ? 0 : Infinity)),
  );
  const next = new Uint8Array(n * n);
  for (let i = 0; i < n; i++) next[i * n + i] = i;
  for (const [a, b] of EDGES) {
    dist[a][b] = dist[b][a] = distance(a, b);
    next[a * n + b] = b;
    next[b * n + a] = a;
  }
  for (let k = 0; k < n; k++)
    for (let i = 0; i < n; i++)
      for (let j = 0; j < n; j++)
        if (dist[i][k] + dist[k][j] < dist[i][j]) {
          dist[i][j] = dist[i][k] + dist[k][j];
          next[i * n + j] = next[i * n + k];
        }
  return next;
})();

export function nearestNode(x: number, y: number): number {
  let best = 0;
  let bestDistance = Infinity;
  for (let i = 0; i < NODES.length; i++) {
    const d = (NODES[i][0] - x) ** 2 + (NODES[i][1] - y) ** 2;
    if (d < bestDistance) {
      best = i;
      bestDistance = d;
    }
  }
  return best;
}
