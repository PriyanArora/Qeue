import { Link } from 'react-router';
import { PATHS } from '@/paths';

/** Pixel "QEUE" wordmark served from public/logo.svg. */
export function Logo() {
  return (
    <Link to={PATHS.home} aria-label="QEUE home" className="inline-flex shrink-0 transition-opacity hover:opacity-80">
      <img src="/logo.svg" alt="" className="h-6 w-auto" />
    </Link>
  );
}
