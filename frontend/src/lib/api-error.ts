export type Violation = { field: string; code: string; message: string };

/** Problem JSON from the backend, turned into one error type the screens can read. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly violations: Violation[];

  constructor(status: number, code: string, message: string, violations: Violation[] = []) {
    super(message);
    this.status = status;
    this.code = code;
    this.violations = violations;
  }
}

export async function toApiError(res: Response): Promise<ApiError> {
  try {
    const body = (await res.json()) as { code?: string; detail?: string; violations?: Violation[] };
    return new ApiError(
      res.status,
      body.code ?? 'ERROR',
      body.detail ?? 'Something went wrong. Please try again.',
      body.violations ?? [],
    );
  } catch {
    return new ApiError(res.status, 'ERROR', 'Something went wrong. Please try again.');
  }
}

export function errorMessage(err: unknown): string {
  if (err instanceof ApiError) return err.message;
  if (err instanceof Error && err.name === 'TypeError') return 'Can\'t reach the server. Check the network.';
  return 'Something went wrong. Please try again.';
}

/** Maps backend field violations onto AntD Form fields. */
export function formErrors(err: unknown): { name: string; errors: string[] }[] {
  if (!(err instanceof ApiError)) return [];
  return err.violations.map((v) => ({ name: v.field, errors: [v.message] }));
}
