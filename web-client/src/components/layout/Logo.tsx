import { Link } from 'react-router';

/** Pixel "QEUE" wordmark served from public/logo.svg. */
export function Logo() {
  return (
    <Link to="/" aria-label="QEUE home" className="inline-flex shrink-0 transition-opacity hover:opacity-80">
      <img src="/logo.svg" alt="" className="h-6 w-auto" />
    </Link>
  );
}
