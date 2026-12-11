import { getApiBaseUrl } from "@/lib/api";

export async function GET(
  request: Request,
  { params }: { params: Promise<{ id: string }> },
) {
  const { id: orderId } = await params;
  const authHeader = request.headers.get("authorization");

  if (!authHeader || !authHeader.startsWith("Bearer ") || authHeader.slice(7).trim() === "") {
    return new Response("Unauthorized", { status: 401 });
  }

  const backendUrl = `${getApiBaseUrl()}/orders/${orderId}/track`;

  try {
    const backendResponse = await fetch(backendUrl, {
      headers: {
        Accept: "text/event-stream",
        Authorization: authHeader,
      },
      cache: "no-store",
    });

    if (!backendResponse.ok || !backendResponse.body) {
      return new Response("Failed to establish SSE connection", {
        status: backendResponse.status,
      });
    }

    // Return a streaming response that proxies the backend SSE
    return new Response(backendResponse.body, {
      headers: {
        "Content-Type": "text/event-stream",
        "Cache-Control": "no-cache, no-transform",
        Connection: "keep-alive",
        "X-Accel-Buffering": "no", // Disable nginx buffering if present
      },
    });
  } catch (error) {
    console.error("SSE proxy error:", error);
    return new Response("Internal Server Error", { status: 500 });
  }
}
