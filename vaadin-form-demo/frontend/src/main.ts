import { DOCUMENT } from '@angular/common'
import { provideHttpClient } from '@angular/common/http'
import { Component, CUSTOM_ELEMENTS_SCHEMA, inject, signal } from '@angular/core'
import { bootstrapApplication } from '@angular/platform-browser'
import { AngularContactForm } from './contact-form'

@Component({
  selector: 'contact-host',
  imports: [AngularContactForm],
  schemas: [CUSTOM_ELEMENTS_SCHEMA],
  template: `
    <main>
      <h1>New contact</h1>
      <p>Both forms save to the same contact database.</p>
      <div class="forms">
        <section aria-labelledby="angular-title">
          <h2 id="angular-title">Angular form</h2>
          <angular-contact-form />
        </section>
        <section aria-labelledby="vaadin-title">
          <h2 id="vaadin-title">Embedded Vaadin form</h2>
          @if (formStatus() === 'loading') {
            <p role="status">Loading Vaadin form…</p>
          }
          @if (formStatus() === 'failed') {
            <p role="alert">The Vaadin form could not load. Reload the page to try again.</p>
          }
          <contact-form></contact-form>
        </section>
      </div>
    </main>
  `,
})
class ContactHost {
  readonly formStatus = signal<'loading' | 'ready' | 'failed'>('loading')

  constructor() {
    const document = inject(DOCUMENT)
    const script = document.createElement('script')
    script.type = 'module'
    script.src = '/vaadin/web-component/contact-form.js'
    script.addEventListener('error', () => this.formStatus.set('failed'), { once: true })
    document.head.appendChild(script)
    void customElements.whenDefined('contact-form').then(() => this.formStatus.set('ready'))
  }
}

bootstrapApplication(ContactHost, { providers: [provideHttpClient()] })
  .catch((error: unknown) => console.error(error))
