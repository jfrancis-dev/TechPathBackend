// Used by request.test.js: the real config pointed at a local fake server, with one profile for each case it covers.
import config from '../promptfooconfig.js';
import { groqProvider } from '../src/groq.js';

export default {
  ...config,
  providers: [groqProvider({ endpoint: process.env.STUB_URL, apiKey: 'fake-key', retryPauseMs: 0 })],
  tests: ['clear-01-helpdesk', 'mixed-01-code-and-people', 'neutral-01-all-neutral', 'mixed-02-data-and-security', 'mixed-03-design-and-testing']
    .map((id) => config.tests.find((test) => test.metadata.id === id)),
};
