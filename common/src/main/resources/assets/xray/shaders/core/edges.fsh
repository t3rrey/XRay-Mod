#version 330

// No discard in here, it stops tile based GPUs like Apple's from skipping the pixels that end up covered

flat in vec4 edgeColor;

out vec4 fragColor;

void main() {
    fragColor = edgeColor;
}
