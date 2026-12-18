export function analysisServer(value: string) {
  const url = new URL(value.trim());
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password ||
      url.pathname !== '/' || url.search || url.hash) throw Error('請輸入電腦位址，例如 http://192.168.1.10:8000');
  return url.origin;
}

export async function api<T>(server: string, path: string, options: RequestInit = {}): Promise<T> {
  let response: Response;
  try {
    response = await fetch(server + path, options);
  } catch (error) {
    if (options.signal?.aborted) throw error;
    throw Error('連不到分析電腦。請確認兩台裝置在同一個 Wi-Fi、後端已啟動，且允許區域網路連線。');
  }
  const body = await response.json();
  if (!response.ok) throw Error(typeof body.detail === 'string' ? body.detail : `伺服器錯誤 ${response.status}`);
  return body as T;
}

export type AnalysisStatus = {
  status: 'processing' | 'completed' | 'error' | 'not_found' | 'stopped';
  percentage?: number;
  duration_ms?: number;
  stats?: {shots: number; baskets: number};
  message?: string;
};
