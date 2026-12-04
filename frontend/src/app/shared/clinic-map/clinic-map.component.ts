import { Component, Input } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';

@Component({
  standalone: true,
  selector: 'app-clinic-map',
  template: `
    <div class="sg-gmap-wrap" [style.height]="height" role="region"
         aria-label="Ubicación en Google Maps del Policlínico Infantil Nuestra Señora del Sagrado Corazón">
      <iframe
        [src]="embedUrl"
        title="Ubicación en Google Maps del Policlínico Infantil Nuestra Señora del Sagrado Corazón"
        loading="lazy"
        referrerpolicy="no-referrer-when-downgrade"
        allowfullscreen>
      </iframe>
    </div>
  `,
  styles: [`
    .sg-gmap-wrap {
      width: 100%;
      border-radius: 0.9rem;
      border: 1px solid #D4E4DA;
      overflow: hidden;
      background: #EEF4F0;
    }
    .sg-gmap-wrap iframe {
      display: block;
      width: 100%;
      height: 100%;
      border: 0;
    }
  `]
})
export class ClinicMapComponent {
  @Input() height = '220px';
  readonly embedUrl: SafeResourceUrl;

  constructor(sanitizer: DomSanitizer) {
    this.embedUrl = sanitizer.bypassSecurityTrustResourceUrl(
      'https://maps.google.com/maps?q=-12.02867,-76.90480&z=17&output=embed'
    );
  }
}
