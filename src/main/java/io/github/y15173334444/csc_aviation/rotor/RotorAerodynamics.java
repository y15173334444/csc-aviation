package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** 给 Sable 原生帆面传入受约束叶片的瞬时速度。 / Feed constrained blade velocities to Sable's own airfoils. */
final class RotorAerodynamics {
    private final ServerSubLevel carrier;
    private final RigidBodyHandle body;
    private final RotorLoad load;
    private final Vector3d velocity;
    private final Vector3d spin;

    RotorAerodynamics(ServerSubLevel carrier, RigidBodyHandle body) {
        this.carrier = carrier;
        this.body = body;
        var mass = carrier.getMassTracker();
        load = new RotorLoad(mass.getMass(), mass.getInertiaTensor());
        velocity = body.getLinearVelocity(new Vector3d());
        spin = body.getAngularVelocity(new Vector3d());
    }

    static boolean usable(MassData mass) {
        return !mass.isInvalid() && Double.isFinite(mass.getMass()) && mass.getCenterOfMass() != null
            && mass.getCenterOfMass().isFinite() && mass.getInertiaTensor().isFinite();
    }

    void collect(CyclicRotorBlockEntity hub, double dt, PhysicsPipeline pipeline) {
        var parent = carrier.logicalPose();
        var axis = parent.orientation().transform(RotorPhysics.axis(hub));
        var origin = new Vector3d();
        int layer = -1;
        float rpm = 0;
        var control = RotorControl.IDLE;
        for (var base : hub.bases().bases()) {
            if (!base.assembled) continue;
            var blade = RotorBaseManager.resolve(carrier.getLevel(), base);
            if (blade == null || blade == carrier) {
                base.releaseContacts();
                continue;
            }
            if (!usable(blade.getMassTracker())) continue;
            base.filterContacts(pipeline, carrier, blade);
            var pose = blade.logicalPose();
            var mass = blade.getMassTracker();
            var rotation = new Quaterniond(parent.orientation()).conjugate().mul(pose.orientation()).normalize();
            var arm = new Vector3d(pose.position()).sub(parent.position());
            var offset = parent.orientation().transformInverse(arm, new Vector3d());
            if (!offset.isFinite() || !rotation.isFinite()) continue;
            load.addMass(mass.getMass(), mass.getInertiaTensor(), rotation, offset);

            var providers = blade.getPlot().getLiftProviders();
            if (providers.isEmpty()) continue;
            // 变距轴穿过本层轴心。两层共用同一机身的来流、质量和冲量累计器。
            // Pivot pitch at this layer's bearing. Both layers share carrier motion and one load accumulator.
            if (base.layer != layer) {
                layer = base.layer;
                parent.transformPosition(RotorPhysics.center(hub, layer), origin);
                rpm = hub.actualRpm(layer);
                control = hub.control(layer);
            }
            double phase = RotorPhysics.phase(hub, base);
            var radial = pose.orientation().transform(new Vector3d(1, 0, 0));
            var relative = RotorKinematics.relativeAngularVelocity(axis, rpm, radial,
                control.pitchRate(phase, rpm));
            var linear = spin.cross(arm, new Vector3d()).add(velocity)
                .add(relative.cross(new Vector3d(pose.position()).sub(origin), new Vector3d()));
            var angular = relative.add(spin);
            if (!linear.isFinite() || !angular.isFinite()) continue;
            var impulse = new Vector3d();
            var torque = new Vector3d();
            for (var ctx : providers) {
                // 与 ServerSubLevel.prePhysicsTick 一致。独立子级无装置变换，原生结果已包含 dt。
                // Match ServerSubLevel.prePhysicsTick. No contraption pose and no second dt factor.
                var sail = (BlockSubLevelLiftProvider) ctx.state().getBlock();
                sail.sable$contributeLiftAndDrag(ctx, blade, null, dt, linear, angular, impulse, torque, null);
            }
            load.addImpulse(impulse, torque, rotation, offset);
        }
    }

    void apply() {
        var response = load.response();
        if (response != null && body.isValid())
            body.applyLinearAndAngularImpulse(response.linear(), response.angular());
    }
}
