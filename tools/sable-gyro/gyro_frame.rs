use rapier3d::math::{Rotation, Vector};
use rapier3d::prelude::{ColliderSet, MassProperties, RigidBodyBuilder};

// 机身不动，只改变惯量主轴与角速度的方向。 / Rotate both the inertia axes and the spin inside the same body.
fn step(frame: Rotation, spin: Vector) -> Vector {
    let props = MassProperties::with_principal_inertia_frame(
        Vector::ZERO, 2.0, Vector::new(1.0 / 3.0, 0.89778646, 0.89778646), frame,
    );
    let mut body = RigidBodyBuilder::dynamic()
        .additional_mass_properties(props)
        .angvel(spin)
        .build();
    body.recompute_mass_properties_from_colliders(&ColliderSet::new());
    body.angvel_with_gyroscopic_forces(0.025)
}

#[test]
fn gyro_follows_principal_axes() {
    let spin = Vector::new(9.0, 0.4, 0.0);
    let expected = step(Rotation::IDENTITY, spin);
    assert!((expected - spin).length() > 0.01, "gyroscopic response disabled");
    for frame in [
        Rotation::from_rotation_y(std::f32::consts::FRAC_PI_2),
        Rotation::from_rotation_x(0.4) * Rotation::from_rotation_z(-0.7),
    ] {
        let actual = step(frame, frame * spin);
        let error = (actual - frame * expected).length();
        assert!(error < 0.00002, "angular velocity error = {error}");
    }
}
