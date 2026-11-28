import type { FieldValues, Path, UseFormSetError } from 'react-hook-form';
import { ApiError } from './api';

/**
 * Shows server-side field errors (the problem's `errors` map) on the matching inputs.
 * Returns the message for a form-level alert, or null when every problem was attached to a field.
 */
export function applyServerErrors<T extends FieldValues>(
  error: unknown,
  setError: UseFormSetError<T>,
  fields: readonly Path<T>[],
): string | null {
  if (!(error instanceof ApiError)) return 'Something went wrong. Try again.';
  const entries = Object.entries(error.fieldErrors);
  let unmatched = entries.length === 0;
  for (const [field, message] of entries) {
    const target = fields.find((name) => name === field);
    if (target) setError(target, { type: 'server', message }, { shouldFocus: true });
    else unmatched = true;
  }
  return unmatched ? error.message : null;
}
