import { Link } from 'react-router';
import { Page } from './Page';

export function NotFoundPage() {
  return (
    <Page title="Page not found" description="The page you are looking for does not exist.">
      <Link to="/">Go to new openings</Link>
    </Page>
  );
}
